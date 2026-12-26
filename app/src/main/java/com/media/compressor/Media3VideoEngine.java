package com.media.compressor;

import android.content.Context;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaMetadataRetriever;
import android.media.metrics.LogSessionId;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.OptIn;
import androidx.media3.common.ColorInfo;
import androidx.media3.common.Effect;
import androidx.media3.common.Format;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.effect.Presentation;
import androidx.media3.transformer.Codec;
import androidx.media3.transformer.Composition;
import androidx.media3.transformer.DefaultEncoderFactory;
import androidx.media3.transformer.EditedMediaItem;
import androidx.media3.transformer.Effects;
import androidx.media3.transformer.ExportException;
import androidx.media3.transformer.ExportResult;
import androidx.media3.transformer.ProgressHolder;
import androidx.media3.transformer.Transformer;
import androidx.media3.transformer.VideoEncoderSettings;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Zero-copy hardware video transcoding powered by AndroidX Media3 Transformer (1.11.x).
 * Runs strictly one task at a time, blocking the calling worker thread while dispatching
 * Transformer operations on the main Looper thread as required by Media3.
 */
final class Media3VideoEngine {

    interface ProgressListener {
        void onProgress(double fraction);
    }

    interface CancelCheck {
        boolean isCancelled();
    }

    static final class Result {
        final boolean ok;
        final boolean cancelled;
        final String error;
        final String attemptUsed;
        final int requestedBitrateBps;

        Result(boolean ok, boolean cancelled, String error) {
            this(ok, cancelled, error, "", 0);
        }

        Result(boolean ok, boolean cancelled, String error, String attemptUsed, int requestedBitrateBps) {
            this.ok = ok;
            this.cancelled = cancelled;
            this.error = error;
            this.attemptUsed = attemptUsed != null ? attemptUsed : "";
            this.requestedBitrateBps = requestedBitrateBps;
        }
    }

    private Media3VideoEngine() {
    }

    /**
     * Best-effort routing check: sends standard modern phone/web formats to Media3's
     * zero-copy hardware pipeline, and routes legacy/unusual containers straight to FFmpeg.
     */
    static boolean isEligibleForMedia3(String ext, String videoCodec, int width, int height, long durationMs) {
        if (durationMs < 1000L) return false;
        if (width <= 0 || height <= 0) return false;
        String e = ext == null ? "" : ext.toLowerCase(Locale.US);
        if (!e.startsWith(".") && !e.isEmpty()) e = "." + e;
        boolean supportedContainer = ".mp4".equals(e)
                || ".mov".equals(e)
                || ".m4v".equals(e)
                || ".mkv".equals(e)
                || ".3gp".equals(e)
                || ".webm".equals(e);
        if (!supportedContainer) return false;

        String c = videoCodec == null ? "" : videoCodec.toLowerCase(Locale.US);
        if (c.isEmpty()) return true; // allow container-eligible clip to try Media3 best-effort
        return c.contains("h264")
                || c.contains("avc")
                || c.contains("hevc")
                || c.contains("h265")
                || c.contains("vp8")
                || c.contains("vp9")
                || c.contains("av1")
                || c.contains("av01");
    }

    private static int readRotationDegrees(Context ctx, File inputFile, Uri safUri) {
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            if (inputFile != null) {
                retriever.setDataSource(inputFile.getAbsolutePath());
            } else if (safUri != null && ctx != null) {
                retriever.setDataSource(ctx, safUri);
            } else {
                return 0;
            }
            String rot = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION);
            if (rot != null) {
                int deg = Integer.parseInt(rot.trim());
                return ((deg % 360) + 360) % 360;
            }
        } catch (Throwable ignored) {
        } finally {
            try {
                retriever.release();
            } catch (Throwable ignored) {
            }
        }
        return 0;
    }

    @OptIn(markerClass = UnstableApi.class)
    static Result transcode(
            Context appCtx,
            File inputFile,
            Uri safUri,
            File outputFile,
            String targetCodec,
            int maxRes,
            long bitrateBps,
            boolean useCbr,
            boolean forceAac,
            int srcWidth,
            int srcHeight,
            ProgressListener progressListener,
            CancelCheck cancelCheck
    ) {
        return transcode(appCtx, inputFile, safUri, outputFile, targetCodec, maxRes, bitrateBps,
                useCbr, forceAac, srcWidth, srcHeight, false, progressListener, cancelCheck);
    }

    @OptIn(markerClass = UnstableApi.class)
    static Result transcode(
            Context appCtx,
            File inputFile,
            Uri safUri,
            File outputFile,
            String targetCodec,
            int maxRes,
            long bitrateBps,
            boolean useCbr,
            boolean forceAac,
            int srcWidth,
            int srcHeight,
            boolean isTightRetry,
            ProgressListener progressListener,
            CancelCheck cancelCheck
    ) {
        if (appCtx == null || outputFile == null || (inputFile == null && safUri == null)) {
            return new Result(false, false, "Missing input or output for Media3.");
        }
        if (outputFile.exists()) {
            outputFile.delete();
        }

        final Uri inputUri = inputFile != null ? Uri.fromFile(inputFile) : safUri;
        final String videoMime = (targetCodec != null && targetCodec.toLowerCase(Locale.US).contains("h264"))
                ? MimeTypes.VIDEO_H264
                : MimeTypes.VIDEO_H265;
        final int safeBitrate = (int) Math.max(350_000L, Math.min(Integer.MAX_VALUE, bitrateBps));

        // Leave headroom below the strict 15.0 MB/min cap so short/high-motion clips don't overshoot.
        final int cbrBitrate;
        final int cbrPeak;
        final int vbrBitrate;
        final int vbrPeak;
        final int nativeBitrate;
        final int nativePeak;
        final String label1;
        final String label2;
        final String label3;
        if (isTightRetry) {
            cbrBitrate = safeBitrate;
            cbrPeak = safeBitrate;
            vbrBitrate = (int) Math.max(350_000L, Math.round(safeBitrate * 0.88));
            vbrPeak = (int) Math.max(vbrBitrate, Math.round(vbrBitrate * 1.05));
            nativeBitrate = (int) Math.max(350_000L, Math.round(safeBitrate * 0.82));
            nativePeak = (int) Math.max(nativeBitrate, Math.round(nativeBitrate * 1.05));
            label1 = "CBR-tight";
            label2 = "VBR-tight";
            label3 = "Native-tight";
        } else {
            cbrBitrate = safeBitrate > 1_000_000
                    ? (int) Math.max(350_000L, Math.round(safeBitrate * 0.82))
                    : (int) Math.max(350_000L, Math.round(safeBitrate * 0.90));
            cbrPeak = cbrBitrate;
            vbrBitrate = (int) Math.max(350_000L, Math.round(safeBitrate * 0.72));
            vbrPeak = (int) Math.max(vbrBitrate, Math.round(vbrBitrate * 1.10));
            nativeBitrate = (int) Math.max(350_000L, Math.round(safeBitrate * 0.68));
            nativePeak = (int) Math.max(nativeBitrate, Math.round(nativeBitrate * 1.10));
            label1 = "CBR";
            label2 = "VBR";
            label3 = "Native";
        }

        // Compute display dimensions accounting for rotation metadata so portrait videos scale accurately.
        int dispW = srcWidth;
        int dispH = srcHeight;
        int rotDeg = readRotationDegrees(appCtx, inputFile, safUri);
        if (rotDeg == 90 || rotDeg == 270) {
            int tmp = dispW;
            dispW = dispH;
            dispH = tmp;
        }

        final List<Effect> videoEffects = new ArrayList<>();
        int longEdge = Math.max(dispW, dispH);
        if (maxRes > 0 && longEdge > maxRes && dispW > 0 && dispH > 0) {
            double scale = ((double) maxRes) / (double) longEdge;
            int targetW = (int) Math.round(dispW * scale);
            int targetH = (int) Math.round(dispH * scale);
            if (targetW % 2 != 0) targetW--;
            if (targetH % 2 != 0) targetH--;
            if (targetW >= 2 && targetH >= 2) {
                videoEffects.add(Presentation.createForWidthAndHeight(
                        targetW, targetH, Presentation.LAYOUT_SCALE_TO_FIT));
            }
        }

        // Attempt 1: strict CBR with enableFallback=false so Media3 fails fast instead of silently
        // dropping our bitrate cap and encoding a bloated file on chipsets that reject CBR.
        Result firstRes = runSingleAttempt(
                appCtx, inputUri, outputFile, videoMime, cbrBitrate, cbrPeak,
                MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR,
                true, false, isTightRetry, forceAac, label1, videoEffects, progressListener, cancelCheck);
        if (firstRes.ok || firstRes.cancelled) {
            return firstRes;
        }

        // Attempt 2: VBR at tighter bitrate + SDR BT.709 color normalization (if chipset rejects CBR or source tags).
        if (cancelCheck != null && cancelCheck.isCancelled()) {
            if (outputFile.exists()) outputFile.delete();
            return new Result(false, true, "Cancelled");
        }
        if (outputFile.exists()) {
            outputFile.delete();
        }
        Result secondRes = runSingleAttempt(
                appCtx, inputUri, outputFile, videoMime, vbrBitrate, vbrPeak,
                MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR,
                true, true, true, forceAac, label2, videoEffects, progressListener, cancelCheck);
        if (secondRes.ok || secondRes.cancelled) {
            return secondRes;
        }

        // Attempt 3: let encoder pick its native bitrate mode at tighter bitrate + SDR BT.709.
        if (cancelCheck != null && cancelCheck.isCancelled()) {
            if (outputFile.exists()) outputFile.delete();
            return new Result(false, true, "Cancelled");
        }
        if (outputFile.exists()) {
            outputFile.delete();
        }
        Result thirdRes = runSingleAttempt(
                appCtx, inputUri, outputFile, videoMime, nativeBitrate, nativePeak,
                MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR,
                false, true, true, forceAac, label3, videoEffects, progressListener, cancelCheck);
        if (thirdRes.ok || thirdRes.cancelled) {
            return thirdRes;
        }
        String combined = firstRes.error;
        if (thirdRes.error != null && !thirdRes.error.isEmpty() && !thirdRes.error.equals(firstRes.error)) {
            combined = "1) " + firstRes.error + " | 3) " + thirdRes.error;
        }
        return new Result(false, false, combined, label3, nativeBitrate);
    }

    @OptIn(markerClass = UnstableApi.class)
    private static final class SanitizingEncoderFactory implements Codec.EncoderFactory {
        private final Codec.EncoderFactory delegate;
        private final boolean normalizeSdrColor;
        private final int targetBitrateBps;
        private final int peakBitrateBps;

        SanitizingEncoderFactory(Codec.EncoderFactory delegate, boolean normalizeSdrColor, int targetBitrateBps, int peakBitrateBps) {
            this.delegate = delegate;
            this.normalizeSdrColor = normalizeSdrColor;
            this.targetBitrateBps = targetBitrateBps;
            this.peakBitrateBps = peakBitrateBps;
        }

        @Override
        public Codec createForAudioEncoding(Format format, LogSessionId logSessionId) throws ExportException {
            return delegate.createForAudioEncoding(format, logSessionId);
        }

        @Override
        public Codec createForVideoEncoding(Format format, LogSessionId logSessionId) throws ExportException {
            Format.Builder fb = format.buildUpon();
            boolean changed = false;

            // Ensure target average and peak bitrates are explicitly applied on chipsets that otherwise retain source bitrate.
            if (targetBitrateBps > 0 && format.averageBitrate != targetBitrateBps) {
                fb.setAverageBitrate(targetBitrateBps);
                changed = true;
            }
            if (peakBitrateBps > 0 && format.peakBitrate != peakBitrateBps) {
                fb.setPeakBitrate(peakBitrateBps);
                changed = true;
            }

            // Prevent mismatched source codec string (e.g. avc1.640028) from being sent to a video/hevc encoder.
            if (format.codecs != null && !format.codecs.isEmpty()) {
                String cLow = format.codecs.toLowerCase(Locale.US);
                boolean isHevcMime = MimeTypes.VIDEO_H265.equals(format.sampleMimeType);
                boolean isAvcMime = MimeTypes.VIDEO_H264.equals(format.sampleMimeType);
                if (isHevcMime && !cLow.startsWith("hvc1") && !cLow.startsWith("hev1")) {
                    fb.setCodecs(null);
                    changed = true;
                } else if (isAvcMime && !cLow.startsWith("avc1") && !cLow.startsWith("avc3")) {
                    fb.setCodecs(null);
                    changed = true;
                }
            }

            // Round unusual fractional frame rates (e.g. 29.946907 -> 30.0) for stricter hardware encoders.
            if (format.frameRate != Format.NO_VALUE && format.frameRate > 0f) {
                float rounded = Math.max(1f, Math.min(240f, (float) Math.round(format.frameRate)));
                if (Math.abs(format.frameRate - rounded) > 0.01f) {
                    fb.setFrameRate(rounded);
                    changed = true;
                }
            }

            if (normalizeSdrColor) {
                fb.setColorInfo(ColorInfo.SDR_BT709_LIMITED);
                changed = true;
            }

            return delegate.createForVideoEncoding(changed ? fb.build() : format, logSessionId);
        }

        @Override
        public boolean audioNeedsEncoding() {
            return delegate.audioNeedsEncoding();
        }

        @Override
        public boolean videoNeedsEncoding() {
            return delegate.videoNeedsEncoding();
        }
    }

    @OptIn(markerClass = UnstableApi.class)
    private static String formatExportError(ExportException ex, String videoMime) {
        if (ex == null) return "Media3 export error";
        StringBuilder sb = new StringBuilder();
        try {
            sb.append(ex.getErrorCodeName());
        } catch (Throwable ignored) {
            sb.append("EXPORT_ERROR");
        }
        String codecLabel = MimeTypes.VIDEO_H265.equals(videoMime) ? "HEVC" : "H.264";
        sb.append(" (").append(codecLabel).append(")");

        Throwable cause = ex.getCause();
        if (cause instanceof MediaCodec.CodecException) {
            MediaCodec.CodecException ce = (MediaCodec.CodecException) cause;
            sb.append(": CodecException err=").append(ce.getErrorCode());
            String diag = ce.getDiagnosticInfo();
            if (diag != null && !diag.trim().isEmpty()) {
                sb.append(" ").append(diag.trim());
            }
        } else if (cause != null && cause.getMessage() != null && !cause.getMessage().trim().isEmpty()) {
            sb.append(": ").append(cause.getMessage().trim());
        } else if (ex.getMessage() != null && !ex.getMessage().trim().isEmpty()) {
            String msg = ex.getMessage().trim();
            // Condense verbose Format(...) dump so the real failure reason stays visible on screen.
            int fmtIdx = msg.indexOf("Format(");
            if (fmtIdx > 0) {
                int endIdx = msg.indexOf("],", fmtIdx);
                if (endIdx < 0) endIdx = msg.indexOf(")", fmtIdx);
                if (endIdx > fmtIdx) {
                    sb.append(": ").append(msg.substring(0, fmtIdx).trim());
                } else {
                    sb.append(": ").append(msg);
                }
            } else {
                sb.append(": ").append(msg);
            }
        }
        return sb.toString().replace('\r', ' ').replace('\n', ' ').trim();
    }

    @OptIn(markerClass = UnstableApi.class)
    private static Result runSingleAttempt(
            Context appCtx,
            Uri inputUri,
            File outputFile,
            String videoMime,
            int safeBitrate,
            int peakBitrate,
            int bitrateMode,
            boolean forceBitrateMode,
            boolean enableFallback,
            boolean normalizeSdrColor,
            boolean forceAac,
            String attemptLabel,
            List<Effect> videoEffects,
            ProgressListener progressListener,
            CancelCheck cancelCheck
    ) {
        final Handler mainHandler = new Handler(Looper.getMainLooper());
        final CountDownLatch latch = new CountDownLatch(1);
        final AtomicBoolean finished = new AtomicBoolean(false);
        final AtomicReference<Result> resultRef = new AtomicReference<>(new Result(false, false, "Media3 did not finish.", attemptLabel, safeBitrate));
        final AtomicReference<Transformer> transformerRef = new AtomicReference<>(null);
        final ProgressHolder progressHolder = new ProgressHolder();

        final Runnable pollRunnable = new Runnable() {
            @Override
            public void run() {
                if (finished.get()) return;
                Transformer t = transformerRef.get();
                if (cancelCheck != null && cancelCheck.isCancelled()) {
                    if (finished.compareAndSet(false, true)) {
                        try {
                            if (t != null) t.cancel();
                        } catch (Throwable ignored) {
                        }
                        if (outputFile.exists()) outputFile.delete();
                        resultRef.set(new Result(false, true, "Cancelled", attemptLabel, safeBitrate));
                        latch.countDown();
                    }
                    return;
                }
                if (t != null) {
                    try {
                        int state = t.getProgress(progressHolder);
                        if (state == Transformer.PROGRESS_STATE_AVAILABLE && progressListener != null) {
                            double frac = Math.max(0.0, Math.min(0.98, progressHolder.progress / 100.0));
                            progressListener.onProgress(frac);
                        }
                    } catch (Throwable ignored) {
                    }
                }
                if (!finished.get()) {
                    mainHandler.postDelayed(this, 350L);
                }
            }
        };

        mainHandler.post(() -> {
            try {
                if (cancelCheck != null && cancelCheck.isCancelled()) {
                    if (finished.compareAndSet(false, true)) {
                        resultRef.set(new Result(false, true, "Cancelled", attemptLabel, safeBitrate));
                        latch.countDown();
                    }
                    return;
                }

                VideoEncoderSettings.Builder esb = new VideoEncoderSettings.Builder()
                        .setBitrate(safeBitrate);
                if (forceBitrateMode) {
                    esb.setBitrateMode(bitrateMode);
                }
                VideoEncoderSettings encoderSettings = esb.build();

                DefaultEncoderFactory baseEncoderFactory = new DefaultEncoderFactory.Builder(appCtx)
                        .setRequestedVideoEncoderSettings(encoderSettings)
                        .setEnableFallback(enableFallback)
                        .build();

                Codec.EncoderFactory encoderFactory = new SanitizingEncoderFactory(baseEncoderFactory, normalizeSdrColor, safeBitrate, peakBitrate);

                Transformer.Builder tb = new Transformer.Builder(appCtx)
                        .setEncoderFactory(encoderFactory)
                        .setVideoMimeType(videoMime);
                if (forceAac) {
                    tb.setAudioMimeType(MimeTypes.AUDIO_AAC);
                }

                tb.addListener(new Transformer.Listener() {
                    @Override
                    public void onCompleted(Composition composition, ExportResult exportResult) {
                        if (finished.compareAndSet(false, true)) {
                            boolean hasFile = outputFile.exists() && outputFile.length() > 0;
                            resultRef.set(new Result(hasFile, false, hasFile ? "" : "Media3 produced empty output.", attemptLabel, safeBitrate));
                            latch.countDown();
                        }
                    }

                    @Override
                    public void onError(Composition composition, ExportResult exportResult, ExportException exportException) {
                        if (finished.compareAndSet(false, true)) {
                            if (outputFile.exists()) outputFile.delete();
                            resultRef.set(new Result(false, false, formatExportError(exportException, videoMime), attemptLabel, safeBitrate));
                            latch.countDown();
                        }
                    }
                });

                Transformer transformer = tb.build();
                transformerRef.set(transformer);

                MediaItem mediaItem = MediaItem.fromUri(inputUri);
                EditedMediaItem.Builder itemBuilder = new EditedMediaItem.Builder(mediaItem);
                if (!videoEffects.isEmpty()) {
                    itemBuilder.setEffects(new Effects(Collections.emptyList(), videoEffects));
                }
                EditedMediaItem editedItem = itemBuilder.build();

                transformer.start(editedItem, outputFile.getAbsolutePath());
                mainHandler.postDelayed(pollRunnable, 350L);
            } catch (Throwable ex) {
                if (finished.compareAndSet(false, true)) {
                    if (outputFile.exists()) outputFile.delete();
                    String msg = ex.getMessage() != null ? ex.getMessage() : ex.getClass().getSimpleName();
                    resultRef.set(new Result(false, false, msg, attemptLabel, safeBitrate));
                    latch.countDown();
                }
            }
        });

        try {
            latch.await();
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            if (finished.compareAndSet(false, true)) {
                mainHandler.post(() -> {
                    try {
                        Transformer t = transformerRef.get();
                        if (t != null) t.cancel();
                    } catch (Throwable ignored) {
                    }
                });
                if (outputFile.exists()) outputFile.delete();
                resultRef.set(new Result(false, true, "Interrupted", attemptLabel, safeBitrate));
            }
        } finally {
            mainHandler.removeCallbacks(pollRunnable);
        }

        Result finalRes = resultRef.get();
        if (!finalRes.ok && outputFile.exists()) {
            outputFile.delete();
        }
        return finalRes;
    }
}
