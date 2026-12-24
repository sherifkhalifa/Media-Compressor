package com.media.compressor;

import android.content.Context;
import android.media.MediaCodecInfo;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.OptIn;
import androidx.media3.common.Effect;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.effect.Presentation;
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
 * Zero-copy hardware video transcoding powered by AndroidX Media3 Transformer (1.4.x).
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

        Result(boolean ok, boolean cancelled, String error) {
            this.ok = ok;
            this.cancelled = cancelled;
            this.error = error;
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
        final int bitrateMode = useCbr
                ? MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR
                : MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR;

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
            int targetH = (int) Math.round(dispH * scale);
            if (targetH % 2 != 0) targetH--;
            if (targetH >= 2) {
                videoEffects.add(Presentation.createForHeight(targetH));
            }
        }

        final Handler mainHandler = new Handler(Looper.getMainLooper());
        final CountDownLatch latch = new CountDownLatch(1);
        final AtomicBoolean finished = new AtomicBoolean(false);
        final AtomicReference<Result> resultRef = new AtomicReference<>(new Result(false, false, "Media3 did not finish."));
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
                        resultRef.set(new Result(false, true, "Cancelled"));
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
                        resultRef.set(new Result(false, true, "Cancelled"));
                        latch.countDown();
                    }
                    return;
                }

                VideoEncoderSettings encoderSettings = new VideoEncoderSettings.Builder()
                        .setBitrate(safeBitrate)
                        .setBitrateMode(bitrateMode)
                        .build();

                DefaultEncoderFactory encoderFactory = new DefaultEncoderFactory.Builder(appCtx)
                        .setRequestedVideoEncoderSettings(encoderSettings)
                        .setEnableFallback(true)
                        .build();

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
                            resultRef.set(new Result(hasFile, false, hasFile ? "" : "Media3 produced empty output."));
                            latch.countDown();
                        }
                    }

                    @Override
                    public void onError(Composition composition, ExportResult exportResult, ExportException exportException) {
                        if (finished.compareAndSet(false, true)) {
                            if (outputFile.exists()) outputFile.delete();
                            String msg = exportException != null && exportException.getMessage() != null
                                    ? exportException.getMessage()
                                    : "Media3 export error";
                            resultRef.set(new Result(false, false, msg));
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
                    resultRef.set(new Result(false, false, msg));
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
                resultRef.set(new Result(false, true, "Interrupted"));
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
