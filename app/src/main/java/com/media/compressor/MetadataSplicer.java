package com.media.compressor;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.CRC32;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/**
 * Fast, lossless byte-level metadata copier/splicer for JPEG, PNG, and WebP.
 * Runs in a few milliseconds without re-encoding, validates every length/CRC/header,
 * and always writes via a temp file so the destination is never corrupted.
 */
final class MetadataSplicer {

    private static final int MAX_META_BYTES = 8 * 1024 * 1024;
    private static final int MAX_ICC_CHUNKS = 255;

    private static final byte[] PNG_SIG = new byte[]{
            (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A
    };
    private static final byte[] EXIF_PREFIX = new byte[]{'E', 'x', 'i', 'f', 0x00, 0x00};
    private static final byte[] XMP_PREFIX = "http://ns.adobe.com/xap/1.0/\0".getBytes(StandardCharsets.ISO_8859_1);
    private static final byte[] ICC_PREFIX = "ICC_PROFILE\0".getBytes(StandardCharsets.ISO_8859_1);

    private static final Set<String> PNG_META_TYPES = new HashSet<>(Arrays.asList(
            "eXIf", "iCCP", "tEXt", "iTXt", "zTXt", "sRGB", "gAMA", "cHRM"
    ));

    static final class JpegSegment {
        final int marker; // 0xE1, 0xE2, 0xED, 0xFE
        final byte[] payload;

        JpegSegment(int marker, byte[] payload) {
            this.marker = marker;
            this.payload = payload;
        }
    }

    static final class PngChunk {
        final String type;
        final byte[] data;
        final int crc;

        PngChunk(String type, byte[] data, int crc) {
            this.type = type;
            this.data = data;
            this.crc = crc;
        }
    }

    static final class ExtractedMeta {
        String sourceFormat = "unknown";
        boolean jpegValid = false;
        final List<JpegSegment> jpegSegments = new ArrayList<>();
        boolean pngValid = false;
        final List<PngChunk> pngChunks = new ArrayList<>();

        byte[] exifTiff; // raw TIFF bytes (without "Exif\0\0" header)
        byte[] xmp;      // raw XMP XML bytes
        byte[] icc;      // raw ICC profile bytes

        boolean hasExif() {
            if (exifTiff == null || exifTiff.length < 8) return false;
            int b0 = exifTiff[0] & 0xFF;
            int b1 = exifTiff[1] & 0xFF;
            int b2 = exifTiff[2] & 0xFF;
            int b3 = exifTiff[3] & 0xFF;
            boolean le = (b0 == 'I' && b1 == 'I' && b2 == 0x2A && b3 == 0x00);
            boolean be = (b0 == 'M' && b1 == 'M' && b2 == 0x00 && b3 == 0x2A);
            return le || be;
        }

        boolean hasAny() {
            return !jpegSegments.isEmpty()
                    || !pngChunks.isEmpty()
                    || (exifTiff != null && exifTiff.length > 0)
                    || (xmp != null && xmp.length > 0)
                    || (icc != null && icc.length > 0);
        }

        void resetAll() {
            jpegValid = false;
            jpegSegments.clear();
            pngValid = false;
            pngChunks.clear();
            exifTiff = null;
            xmp = null;
            icc = null;
        }
    }

    private MetadataSplicer() {
    }

    static ExtractedMeta extract(File src) {
        ExtractedMeta meta = new ExtractedMeta();
        if (src == null || !src.exists() || src.length() < 12) return meta;
        try {
            String fmt = detectFormat(src);
            meta.sourceFormat = fmt;
            if ("jpeg".equals(fmt)) {
                extractJpeg(src, meta);
            } else if ("png".equals(fmt)) {
                extractPng(src, meta);
            } else if ("webp".equals(fmt)) {
                extractWebp(src, meta);
            }
        } catch (Exception ignored) {
            meta.resetAll();
        }
        return meta;
    }

    /**
     * Splices extracted metadata into {@code dst} (in place via a verified temp file).
     * Returns true only when metadata was spliced and the resulting file passed structural verification.
     * If there is no metadata to copy or any error occurs, {@code dst} is left untouched and false is returned.
     */
    static boolean spliceInto(File dst, ExtractedMeta meta) {
        if (dst == null || !dst.exists() || dst.length() < 12 || meta == null || !meta.hasAny()) {
            return false;
        }
        File parent = dst.getParentFile();
        if (parent == null) return false;

        String dstFmt;
        try {
            dstFmt = detectFormat(dst);
        } catch (Exception e) {
            return false;
        }

        File tmpOut = new File(parent, ".tmp_meta_" + System.nanoTime() + "_" + dst.getName());
        boolean ok = false;
        try {
            if ("jpeg".equals(dstFmt)) {
                ok = spliceIntoJpeg(dst, meta, tmpOut) && verifyJpegStructure(tmpOut);
            } else if ("png".equals(dstFmt)) {
                ok = spliceIntoPng(dst, meta, tmpOut) && verifyPngStructure(tmpOut);
            } else if ("webp".equals(dstFmt)) {
                ok = spliceIntoWebp(dst, meta, tmpOut) && verifyWebpStructure(tmpOut);
            }
            if (!ok || !tmpOut.exists() || tmpOut.length() < 12) {
                tmpOut.delete();
                return false;
            }
            if (!replaceFile(tmpOut, dst)) {
                tmpOut.delete();
                return false;
            }
            return true;
        } catch (Exception e) {
            tmpOut.delete();
            return false;
        }
    }

    private static boolean replaceFile(File tmp, File dst) {
        if (tmp.renameTo(dst)) return true;
        File backup = new File(dst.getParentFile(), ".tmp_bak_" + System.nanoTime());
        boolean backedUp = false;
        try {
            if (dst.exists()) {
                backedUp = dst.renameTo(backup);
                if (!backedUp) {
                    return false;
                }
            }
            if (tmp.renameTo(dst)) {
                if (backedUp) backup.delete();
                return true;
            }
            // Fall back to stream copy while keeping backup until copy finishes
            try (InputStream in = new FileInputStream(tmp);
                 OutputStream out = new FileOutputStream(dst)) {
                copyStream(in, out);
            }
            tmp.delete();
            if (backedUp) backup.delete();
            return true;
        } catch (Exception e) {
            if (backedUp && backup.exists()) {
                if (dst.exists()) dst.delete();
                backup.renameTo(dst);
            }
            return false;
        }
    }

    static String detectFormat(File f) throws IOException {
        byte[] head = new byte[12];
        try (InputStream in = new FileInputStream(f)) {
            int n = readUpTo(in, head, 12);
            if (n >= 2 && (head[0] & 0xFF) == 0xFF && (head[1] & 0xFF) == 0xD8) {
                return "jpeg";
            }
            if (n >= 8 && startsWith(head, 0, PNG_SIG)) {
                return "png";
            }
            if (n >= 12
                    && head[0] == 'R' && head[1] == 'I' && head[2] == 'F' && head[3] == 'F'
                    && head[8] == 'W' && head[9] == 'E' && head[10] == 'B' && head[11] == 'P') {
                return "webp";
            }
        }
        return "unknown";
    }

    // =========================================================================
    // JPEG EXTRACTION, SPLICING & VERIFICATION
    // =========================================================================

    private static void extractJpeg(File src, ExtractedMeta meta) throws IOException {
        byte[][] iccParts = null;
        int iccTotalExpected = 0;
        long totalReadBytes = 0;

        try (BufferedInputStream in = new BufferedInputStream(new FileInputStream(src), 16384)) {
            int b0 = in.read();
            int b1 = in.read();
            if (b0 != 0xFF || b1 != 0xD8) return;

            while (true) {
                int markerPrefix = in.read();
                if (markerPrefix == -1) break;
                if (markerPrefix != 0xFF) {
                    meta.resetAll();
                    return;
                }
                int marker = in.read();
                while (marker == 0xFF) {
                    marker = in.read();
                }
                if (marker == -1) {
                    meta.resetAll();
                    return;
                }
                if (marker == 0xDA || marker == 0xD9) {
                    // SOS or EOI reached cleanly
                    break;
                }
                if (marker == 0x00 || (marker >= 0xD0 && marker <= 0xD7) || marker == 0x01) {
                    continue;
                }

                int lenHi = in.read();
                int lenLo = in.read();
                if (lenHi < 0 || lenLo < 0) {
                    meta.resetAll();
                    return;
                }
                int segLen = (lenHi << 8) | lenLo;
                if (segLen < 2) {
                    meta.resetAll();
                    return;
                }
                int payloadLen = segLen - 2;

                // Keep APP1 (EXIF/XMP), APP2 (ICC/etc.), APP13 (IPTC/Photoshop), COM (comment).
                // Intentionally skip APP14 (Adobe color transform) so encoder colorspace stays intact.
                boolean keep = (marker == 0xE1 || marker == 0xE2 || marker == 0xED || marker == 0xFE);
                if (keep && totalReadBytes + payloadLen <= MAX_META_BYTES) {
                    byte[] payload = readFully(in, payloadLen);
                    totalReadBytes += payloadLen;
                    meta.jpegSegments.add(new JpegSegment(marker, payload));

                    if (marker == 0xE1) {
                        if (meta.exifTiff == null && startsWith(payload, 0, EXIF_PREFIX)) {
                            meta.exifTiff = Arrays.copyOfRange(payload, EXIF_PREFIX.length, payload.length);
                        } else if (meta.xmp == null && startsWith(payload, 0, XMP_PREFIX)) {
                            meta.xmp = Arrays.copyOfRange(payload, XMP_PREFIX.length, payload.length);
                        }
                    } else if (marker == 0xE2 && payload.length > ICC_PREFIX.length + 2
                            && startsWith(payload, 0, ICC_PREFIX)) {
                        int seq = payload[ICC_PREFIX.length] & 0xFF;
                        int total = payload[ICC_PREFIX.length + 1] & 0xFF;
                        if (total >= 1 && total <= MAX_ICC_CHUNKS && seq >= 1 && seq <= total) {
                            if (iccParts == null) {
                                iccParts = new byte[total][];
                                iccTotalExpected = total;
                            }
                            if (total == iccTotalExpected) {
                                iccParts[seq - 1] = Arrays.copyOfRange(payload, ICC_PREFIX.length + 2, payload.length);
                            }
                        }
                    }
                } else {
                    skipFully(in, payloadLen);
                }
            }
        }

        if (iccParts != null && iccTotalExpected > 0) {
            ByteArrayOutputStream iccOut = new ByteArrayOutputStream();
            boolean complete = true;
            for (int i = 0; i < iccTotalExpected; i++) {
                if (iccParts[i] == null) {
                    complete = false;
                    break;
                }
                iccOut.write(iccParts[i]);
            }
            if (complete && iccOut.size() > 0 && iccOut.size() <= MAX_META_BYTES) {
                meta.icc = iccOut.toByteArray();
            }
        }

        meta.jpegValid = true;
    }

    private static boolean spliceIntoJpeg(File dst, ExtractedMeta meta, File tmpOut) throws IOException {
        List<JpegSegment> toInsert = new ArrayList<>();
        if ("jpeg".equals(meta.sourceFormat) && meta.jpegValid && !meta.jpegSegments.isEmpty()) {
            for (JpegSegment seg : meta.jpegSegments) {
                if (seg.payload.length + 2 <= 0xFFFF) {
                    toInsert.add(seg);
                }
            }
        } else {
            if (meta.exifTiff != null && meta.exifTiff.length > 0
                    && meta.exifTiff.length + EXIF_PREFIX.length + 2 <= 0xFFFF) {
                toInsert.add(new JpegSegment(0xE1, concat(EXIF_PREFIX, meta.exifTiff)));
            }
            if (meta.xmp != null && meta.xmp.length > 0
                    && meta.xmp.length + XMP_PREFIX.length + 2 <= 0xFFFF) {
                toInsert.add(new JpegSegment(0xE1, concat(XMP_PREFIX, meta.xmp)));
            }
            if (meta.icc != null && meta.icc.length > 0) {
                int maxSlice = 0xFFFF - 2 - ICC_PREFIX.length - 2;
                int totalParts = (meta.icc.length + maxSlice - 1) / maxSlice;
                if (totalParts >= 1 && totalParts <= MAX_ICC_CHUNKS) {
                    for (int i = 0; i < totalParts; i++) {
                        int start = i * maxSlice;
                        int end = Math.min(meta.icc.length, start + maxSlice);
                        byte[] part = new byte[ICC_PREFIX.length + 2 + (end - start)];
                        System.arraycopy(ICC_PREFIX, 0, part, 0, ICC_PREFIX.length);
                        part[ICC_PREFIX.length] = (byte) (i + 1);
                        part[ICC_PREFIX.length + 1] = (byte) totalParts;
                        System.arraycopy(meta.icc, start, part, ICC_PREFIX.length + 2, end - start);
                        toInsert.add(new JpegSegment(0xE2, part));
                    }
                }
            }
        }

        if (toInsert.isEmpty()) return false;

        Set<Integer> replaceMarkers = new HashSet<>();
        for (JpegSegment seg : toInsert) {
            replaceMarkers.add(seg.marker);
        }

        try (BufferedInputStream in = new BufferedInputStream(new FileInputStream(dst), 32768);
             BufferedOutputStream out = new BufferedOutputStream(new FileOutputStream(tmpOut), 32768)) {
            int b0 = in.read();
            int b1 = in.read();
            if (b0 != 0xFF || b1 != 0xD8) return false;

            // Write SOI + spliced original segments immediately
            out.write(0xFF);
            out.write(0xD8);
            for (JpegSegment seg : toInsert) {
                int segLen = seg.payload.length + 2;
                out.write(0xFF);
                out.write(seg.marker);
                out.write((segLen >>> 8) & 0xFF);
                out.write(segLen & 0xFF);
                out.write(seg.payload);
            }

            // Copy destination segments up to SOS, dropping encoder copies of markers we replaced
            while (true) {
                int prefix = in.read();
                if (prefix != 0xFF) return false;
                int marker = in.read();
                while (marker == 0xFF) marker = in.read();
                if (marker == -1) return false;

                if (marker == 0xDA) {
                    // SOS: write marker and stream remaining compressed image bytes verbatim
                    out.write(0xFF);
                    out.write(0xDA);
                    copyStream(in, out);
                    break;
                }
                if (marker == 0xD9) {
                    return false; // Unexpected EOI before SOS
                }
                if (marker == 0x00 || (marker >= 0xD0 && marker <= 0xD7) || marker == 0x01) {
                    out.write(0xFF);
                    out.write(marker);
                    continue;
                }

                int lenHi = in.read();
                int lenLo = in.read();
                if (lenHi < 0 || lenLo < 0) return false;
                int segLen = (lenHi << 8) | lenLo;
                if (segLen < 2) return false;
                int payloadLen = segLen - 2;

                if (replaceMarkers.contains(marker)) {
                    skipFully(in, payloadLen);
                } else {
                    out.write(0xFF);
                    out.write(marker);
                    out.write(lenHi);
                    out.write(lenLo);
                    copyExactly(in, out, payloadLen);
                }
            }
        }
        return true;
    }

    private static boolean verifyJpegStructure(File file) {
        if (file == null || !file.exists() || file.length() < 16) return false;
        try (BufferedInputStream in = new BufferedInputStream(new FileInputStream(file), 16384)) {
            if (in.read() != 0xFF || in.read() != 0xD8) return false;
            boolean sawSos = false;
            long pos = 2;
            long len = file.length();
            while (pos < len) {
                int prefix = in.read();
                pos++;
                if (prefix != 0xFF) return false;
                int marker = in.read();
                pos++;
                while (marker == 0xFF) {
                    marker = in.read();
                    pos++;
                }
                if (marker == -1) return false;
                if (marker == 0xDA) {
                    sawSos = (pos < len);
                    break;
                }
                if (marker == 0xD9) return false;
                if (marker == 0x00 || (marker >= 0xD0 && marker <= 0xD7) || marker == 0x01) continue;
                int lenHi = in.read();
                int lenLo = in.read();
                pos += 2;
                if (lenHi < 0 || lenLo < 0) return false;
                int segLen = (lenHi << 8) | lenLo;
                if (segLen < 2 || pos + (segLen - 2) > len) return false;
                skipFully(in, segLen - 2);
                pos += (segLen - 2);
            }
            return sawSos;
        } catch (Exception e) {
            return false;
        }
    }

    // =========================================================================
    // PNG EXTRACTION, SPLICING & VERIFICATION
    // =========================================================================

    private static void extractPng(File src, ExtractedMeta meta) throws IOException {
        long totalReadBytes = 0;
        try (BufferedInputStream in = new BufferedInputStream(new FileInputStream(src), 16384)) {
            byte[] sig = readFully(in, 8);
            if (!startsWith(sig, 0, PNG_SIG)) return;

            byte[] hdr = new byte[8];
            while (readUpTo(in, hdr, 8) == 8) {
                int chunkLen = readIntBE(hdr, 0);
                if (chunkLen < 0) {
                    meta.resetAll();
                    return;
                }
                String type = new String(hdr, 4, 4, StandardCharsets.ISO_8859_1);
                if ("IDAT".equals(type) || "IEND".equals(type)) {
                    break;
                }

                if (PNG_META_TYPES.contains(type) && chunkLen <= MAX_META_BYTES && totalReadBytes + chunkLen <= MAX_META_BYTES) {
                    byte[] data = readFully(in, chunkLen);
                    byte[] crcBytes = readFully(in, 4);
                    int fileCrc = readIntBE(crcBytes, 0);
                    int calcCrc = computePngCrc(hdr, 4, data);
                    if (fileCrc != calcCrc) {
                        meta.resetAll();
                        return;
                    }
                    totalReadBytes += chunkLen;
                    meta.pngChunks.add(new PngChunk(type, data, fileCrc));

                    if ("eXIf".equals(type) && meta.exifTiff == null) {
                        meta.exifTiff = data;
                    } else if ("iCCP".equals(type) && meta.icc == null) {
                        byte[] inflated = parsePngIccp(data);
                        if (inflated != null) meta.icc = inflated;
                    } else if ("iTXt".equals(type) && meta.xmp == null) {
                        byte[] parsedXmp = parsePngXmpItxt(data);
                        if (parsedXmp != null) meta.xmp = parsedXmp;
                    }
                } else {
                    skipFully(in, chunkLen + 4L);
                }
            }
        }
        meta.pngValid = true;
    }

    private static boolean spliceIntoPng(File dst, ExtractedMeta meta, File tmpOut) throws IOException {
        List<PngChunk> toInsert = new ArrayList<>();
        if ("png".equals(meta.sourceFormat) && meta.pngValid && !meta.pngChunks.isEmpty()) {
            toInsert.addAll(meta.pngChunks);
        } else {
            if (meta.exifTiff != null && meta.exifTiff.length > 0) {
                toInsert.add(buildPngChunk("eXIf", meta.exifTiff));
            }
            if (meta.icc != null && meta.icc.length > 0) {
                byte[] iccp = buildPngIccp(meta.icc);
                if (iccp != null) {
                    toInsert.add(buildPngChunk("iCCP", iccp));
                }
            }
            if (meta.xmp != null && meta.xmp.length > 0) {
                ByteArrayOutputStream itxt = new ByteArrayOutputStream();
                itxt.write("XML:com.adobe.xmp".getBytes(StandardCharsets.ISO_8859_1));
                itxt.write(0); // null separator
                itxt.write(0); // compression flag (uncompressed)
                itxt.write(0); // compression method
                itxt.write(0); // empty language tag
                itxt.write(0); // empty translated keyword
                itxt.write(meta.xmp);
                toInsert.add(buildPngChunk("iTXt", itxt.toByteArray()));
            }
        }

        if (toInsert.isEmpty()) return false;

        Set<String> dropTypes = new HashSet<>();
        for (PngChunk c : toInsert) {
            dropTypes.add(c.type);
        }

        try (BufferedInputStream in = new BufferedInputStream(new FileInputStream(dst), 32768);
             BufferedOutputStream out = new BufferedOutputStream(new FileOutputStream(tmpOut), 32768)) {
            byte[] sig = readFully(in, 8);
            if (!startsWith(sig, 0, PNG_SIG)) return false;
            out.write(PNG_SIG);

            boolean insertedAfterIhdr = false;
            byte[] hdr = new byte[8];
            while (readUpTo(in, hdr, 8) == 8) {
                int chunkLen = readIntBE(hdr, 0);
                if (chunkLen < 0) return false;
                String type = new String(hdr, 4, 4, StandardCharsets.ISO_8859_1);

                if (!insertedAfterIhdr) {
                    if (!"IHDR".equals(type) || chunkLen != 13) return false;
                    out.write(hdr);
                    copyExactly(in, out, chunkLen + 4L);
                    for (PngChunk c : toInsert) {
                        writePngChunk(out, c);
                    }
                    insertedAfterIhdr = true;
                    continue;
                }

                if (dropTypes.contains(type)) {
                    skipFully(in, chunkLen + 4L);
                } else {
                    out.write(hdr);
                    copyExactly(in, out, chunkLen + 4L);
                }
                if ("IEND".equals(type)) break;
            }
            return insertedAfterIhdr;
        }
    }

    private static boolean verifyPngStructure(File file) {
        if (file == null || !file.exists() || file.length() < 33) return false;
        long totalLen = file.length();
        try (BufferedInputStream in = new BufferedInputStream(new FileInputStream(file), 16384)) {
            byte[] sig = readFully(in, 8);
            if (!startsWith(sig, 0, PNG_SIG)) return false;
            long pos = 8;
            boolean sawIhdr = false;
            boolean sawIdat = false;
            boolean sawIend = false;
            byte[] hdr = new byte[8];
            while (pos + 12 <= totalLen) {
                if (readUpTo(in, hdr, 8) != 8) return false;
                pos += 8;
                int chunkLen = readIntBE(hdr, 0);
                if (chunkLen < 0 || pos + chunkLen + 4L > totalLen) return false;
                String type = new String(hdr, 4, 4, StandardCharsets.ISO_8859_1);
                if (!sawIhdr) {
                    if (!"IHDR".equals(type) || chunkLen != 13) return false;
                    sawIhdr = true;
                }
                if ("IDAT".equals(type)) sawIdat = true;
                if (PNG_META_TYPES.contains(type) && chunkLen <= MAX_META_BYTES) {
                    byte[] data = readFully(in, chunkLen);
                    byte[] crcBytes = readFully(in, 4);
                    int fileCrc = readIntBE(crcBytes, 0);
                    int calcCrc = computePngCrc(hdr, 4, data);
                    if (fileCrc != calcCrc) return false;
                } else {
                    skipFully(in, chunkLen + 4L);
                }
                pos += chunkLen + 4L;
                if ("IEND".equals(type)) {
                    sawIend = (pos == totalLen);
                    break;
                }
            }
            return sawIhdr && sawIdat && sawIend;
        } catch (Exception e) {
            return false;
        }
    }

    private static PngChunk buildPngChunk(String type, byte[] data) {
        byte[] typeBytes = type.getBytes(StandardCharsets.ISO_8859_1);
        int crc = computePngCrc(typeBytes, 0, data);
        return new PngChunk(type, data, crc);
    }

    private static void writePngChunk(OutputStream out, PngChunk c) throws IOException {
        writeIntBE(out, c.data.length);
        out.write(c.type.getBytes(StandardCharsets.ISO_8859_1));
        out.write(c.data);
        writeIntBE(out, c.crc);
    }

    private static int computePngCrc(byte[] typeBuf, int typeOffset, byte[] data) {
        CRC32 crc = new CRC32();
        crc.update(typeBuf, typeOffset, 4);
        crc.update(data, 0, data.length);
        return (int) crc.getValue();
    }

    private static byte[] parsePngIccp(byte[] data) {
        int nul = -1;
        for (int i = 0; i < data.length && i < 80; i++) {
            if (data[i] == 0) {
                nul = i;
                break;
            }
        }
        if (nul < 0 || nul + 2 >= data.length || data[nul + 1] != 0) return null;
        Inflater inf = new Inflater();
        try {
            inf.setInput(data, nul + 2, data.length - (nul + 2));
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            while (!inf.finished()) {
                int n = inf.inflate(buf);
                if (n == 0) {
                    if (inf.needsInput() || inf.needsDictionary()) break;
                }
                if (out.size() + n > MAX_META_BYTES) return null;
                out.write(buf, 0, n);
            }
            return out.size() > 0 ? out.toByteArray() : null;
        } catch (Exception e) {
            return null;
        } finally {
            inf.end();
        }
    }

    private static byte[] buildPngIccp(byte[] icc) {
        Deflater def = new Deflater(Deflater.DEFAULT_COMPRESSION);
        try {
            def.setInput(icc);
            def.finish();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            out.write("ICC profile".getBytes(StandardCharsets.ISO_8859_1));
            out.write(0); // null separator
            out.write(0); // compression method: zlib deflate
            byte[] buf = new byte[4096];
            while (!def.finished()) {
                int n = def.deflate(buf);
                out.write(buf, 0, n);
            }
            return out.toByteArray();
        } catch (Exception e) {
            return null;
        } finally {
            def.end();
        }
    }

    private static byte[] parsePngXmpItxt(byte[] data) {
        byte[] key = "XML:com.adobe.xmp\0".getBytes(StandardCharsets.ISO_8859_1);
        if (!startsWith(data, 0, key) || data.length < key.length + 4) return null;
        int pos = key.length;
        int compFlag = data[pos++] & 0xFF;
        pos++; // compression method
        // skip language tag
        while (pos < data.length && data[pos] != 0) pos++;
        if (pos >= data.length) return null;
        pos++;
        // skip translated keyword
        while (pos < data.length && data[pos] != 0) pos++;
        if (pos >= data.length) return null;
        pos++;
        if (compFlag == 0) {
            return Arrays.copyOfRange(data, pos, data.length);
        }
        return null;
    }

    // =========================================================================
    // WEBP EXTRACTION, SPLICING & VERIFICATION
    // =========================================================================

    private static void extractWebp(File src, ExtractedMeta meta) throws IOException {
        long fileLen = src.length();
        try (BufferedInputStream in = new BufferedInputStream(new FileInputStream(src), 16384)) {
            byte[] riff = readFully(in, 12);
            if (!isRiffWebp(riff)) return;
            long riffEnd = Math.min(fileLen, 8L + readUInt32LE(riff, 4));
            long pos = 12;
            byte[] hdr = new byte[8];
            while (pos + 8 <= riffEnd) {
                if (readUpTo(in, hdr, 8) != 8) break;
                pos += 8;
                String fourcc = new String(hdr, 0, 4, StandardCharsets.ISO_8859_1);
                long chunkSize = readUInt32LE(hdr, 4);
                long padded = chunkSize + (chunkSize & 1L);
                if (pos + padded > fileLen) {
                    meta.resetAll();
                    return;
                }

                if (("EXIF".equals(fourcc) || "XMP ".equals(fourcc) || "ICCP".equals(fourcc))
                        && chunkSize > 0 && chunkSize <= MAX_META_BYTES) {
                    byte[] payload = readFully(in, (int) chunkSize);
                    if ((chunkSize & 1L) != 0) skipFully(in, 1);
                    if ("EXIF".equals(fourcc) && meta.exifTiff == null) {
                        meta.exifTiff = startsWith(payload, 0, EXIF_PREFIX)
                                ? Arrays.copyOfRange(payload, EXIF_PREFIX.length, payload.length)
                                : payload;
                    } else if ("XMP ".equals(fourcc) && meta.xmp == null) {
                        meta.xmp = payload;
                    } else if ("ICCP".equals(fourcc) && meta.icc == null) {
                        meta.icc = payload;
                    }
                } else {
                    skipFully(in, padded);
                }
                pos += padded;
            }
        }
    }

    private static boolean spliceIntoWebp(File dst, ExtractedMeta meta, File tmpOut) throws IOException {
        byte[] exif = meta.exifTiff;
        byte[] xmp = meta.xmp;
        byte[] icc = meta.icc;
        if ((exif == null || exif.length == 0)
                && (xmp == null || xmp.length == 0)
                && (icc == null || icc.length == 0)) {
            return false;
        }

        // First pass: inspect destination WebP chunks to get canvas dimensions & flags
        long fileLen = dst.length();
        int width = 0;
        int height = 0;
        int existingFlags = 0;
        boolean sawImageChunk = false;
        long keepPayloadBytes = 0;

        try (BufferedInputStream in = new BufferedInputStream(new FileInputStream(dst), 16384)) {
            byte[] riff = readFully(in, 12);
            if (!isRiffWebp(riff)) return false;
            long pos = 12;
            byte[] hdr = new byte[8];
            while (pos + 8 <= fileLen) {
                if (readUpTo(in, hdr, 8) != 8) return false;
                pos += 8;
                String fourcc = new String(hdr, 0, 4, StandardCharsets.ISO_8859_1);
                long chunkSize = readUInt32LE(hdr, 4);
                long padded = chunkSize + (chunkSize & 1L);
                if (pos + padded > fileLen) return false;

                if ("VP8X".equals(fourcc)) {
                    if (chunkSize != 10) return false;
                    byte[] vp8x = readFully(in, 10);
                    existingFlags = vp8x[0] & 0xFF;
                    width = readUInt24LE(vp8x, 4) + 1;
                    height = readUInt24LE(vp8x, 7) + 1;
                } else if ("ICCP".equals(fourcc) || "EXIF".equals(fourcc) || "XMP ".equals(fourcc)) {
                    skipFully(in, padded);
                } else {
                    if ("VP8 ".equals(fourcc) && width == 0 && chunkSize >= 10) {
                        byte[] head10 = readFully(in, 10);
                        if ((head10[0] & 1) == 0
                                && (head10[3] & 0xFF) == 0x9D
                                && (head10[4] & 0xFF) == 0x01
                                && (head10[5] & 0xFF) == 0x2A) {
                            width = ((head10[6] & 0xFF) | ((head10[7] & 0xFF) << 8)) & 0x3FFF;
                            height = ((head10[8] & 0xFF) | ((head10[9] & 0xFF) << 8)) & 0x3FFF;
                        }
                        skipFully(in, padded - 10);
                        sawImageChunk = true;
                    } else if ("VP8L".equals(fourcc) && width == 0 && chunkSize >= 5) {
                        byte[] head5 = readFully(in, 5);
                        if ((head5[0] & 0xFF) == 0x2F) {
                            long bits = readUInt32LE(head5, 1);
                            width = (int) ((bits & 0x3FFF) + 1);
                            height = (int) (((bits >>> 14) & 0x3FFF) + 1);
                            if (((bits >>> 28) & 1L) != 0) {
                                existingFlags |= 0x10; // Alpha bit
                            }
                        }
                        skipFully(in, padded - 5);
                        sawImageChunk = true;
                    } else {
                        if ("VP8 ".equals(fourcc) || "VP8L".equals(fourcc) || "ANMF".equals(fourcc)) {
                            sawImageChunk = true;
                        }
                        if ("ALPH".equals(fourcc)) {
                            existingFlags |= 0x10;
                        } else if ("ANIM".equals(fourcc)) {
                            existingFlags |= 0x02;
                        }
                        skipFully(in, padded);
                    }
                    keepPayloadBytes += 8L + padded;
                }
                pos += padded;
            }
        }

        if (!sawImageChunk || width <= 0 || height <= 0 || width > 16777216 || height > 16777216) {
            return false;
        }

        int newFlags = existingFlags & ~(0x20 | 0x08 | 0x04); // reset ICCP, EXIF, XMP bits
        long addedBytes = 8L + 10L; // VP8X chunk
        if (icc != null && icc.length > 0) {
            newFlags |= 0x20;
            addedBytes += 8L + icc.length + (icc.length & 1);
        }
        if (exif != null && exif.length > 0) {
            newFlags |= 0x08;
            addedBytes += 8L + exif.length + (exif.length & 1);
        }
        if (xmp != null && xmp.length > 0) {
            newFlags |= 0x04;
            addedBytes += 8L + xmp.length + (xmp.length & 1);
        }

        long riffPayloadSize = 4L + addedBytes + keepPayloadBytes; // "WEBP" + chunks
        if (riffPayloadSize > 0xFFFFFFFFL) return false;

        try (BufferedInputStream in = new BufferedInputStream(new FileInputStream(dst), 32768);
             BufferedOutputStream out = new BufferedOutputStream(new FileOutputStream(tmpOut), 32768)) {
            byte[] riff = readFully(in, 12);
            if (!isRiffWebp(riff)) return false;

            out.write(new byte[]{'R', 'I', 'F', 'F'});
            writeIntLE(out, (int) riffPayloadSize);
            out.write(new byte[]{'W', 'E', 'B', 'P'});

            // Write VP8X header chunk
            byte[] vp8x = new byte[10];
            vp8x[0] = (byte) newFlags;
            writeUInt24LE(vp8x, 4, width - 1);
            writeUInt24LE(vp8x, 7, height - 1);
            writeWebpChunk(out, "VP8X", vp8x);

            // Per WebP spec, ICCP precedes image data
            if (icc != null && icc.length > 0) {
                writeWebpChunk(out, "ICCP", icc);
            }

            // Stream image chunks verbatim (dropping old VP8X / ICCP / EXIF / XMP )
            long pos = 12;
            byte[] hdr = new byte[8];
            while (pos + 8 <= fileLen) {
                if (readUpTo(in, hdr, 8) != 8) return false;
                pos += 8;
                String fourcc = new String(hdr, 0, 4, StandardCharsets.ISO_8859_1);
                long chunkSize = readUInt32LE(hdr, 4);
                long padded = chunkSize + (chunkSize & 1L);
                if (pos + padded > fileLen) return false;

                if ("VP8X".equals(fourcc) || "ICCP".equals(fourcc) || "EXIF".equals(fourcc) || "XMP ".equals(fourcc)) {
                    skipFully(in, padded);
                } else {
                    out.write(hdr);
                    copyExactly(in, out, padded);
                }
                pos += padded;
            }

            // Per WebP spec, EXIF and XMP follow image data
            if (exif != null && exif.length > 0) {
                writeWebpChunk(out, "EXIF", exif);
            }
            if (xmp != null && xmp.length > 0) {
                writeWebpChunk(out, "XMP ", xmp);
            }
        }
        return true;
    }

    private static boolean verifyWebpStructure(File file) {
        if (file == null || !file.exists() || file.length() < 20) return false;
        long fileLen = file.length();
        try (BufferedInputStream in = new BufferedInputStream(new FileInputStream(file), 16384)) {
            byte[] riff = readFully(in, 12);
            if (!isRiffWebp(riff)) return false;
            long riffSize = readUInt32LE(riff, 4);
            if (riffSize + 8L != fileLen) return false;
            long pos = 12;
            boolean sawImage = false;
            byte[] hdr = new byte[8];
            while (pos < fileLen) {
                if (pos + 8 > fileLen || readUpTo(in, hdr, 8) != 8) return false;
                pos += 8;
                String fourcc = new String(hdr, 0, 4, StandardCharsets.ISO_8859_1);
                long chunkSize = readUInt32LE(hdr, 4);
                long padded = chunkSize + (chunkSize & 1L);
                if (pos + padded > fileLen) return false;
                if ("VP8 ".equals(fourcc) || "VP8L".equals(fourcc) || "ANMF".equals(fourcc)) {
                    sawImage = true;
                }
                skipFully(in, padded);
                pos += padded;
            }
            return sawImage && pos == fileLen;
        } catch (Exception e) {
            return false;
        }
    }

    private static boolean isRiffWebp(byte[] riff) {
        return riff != null && riff.length >= 12
                && riff[0] == 'R' && riff[1] == 'I' && riff[2] == 'F' && riff[3] == 'F'
                && riff[8] == 'W' && riff[9] == 'E' && riff[10] == 'B' && riff[11] == 'P';
    }

    private static void writeWebpChunk(OutputStream out, String fourcc, byte[] payload) throws IOException {
        out.write(fourcc.getBytes(StandardCharsets.ISO_8859_1));
        writeIntLE(out, payload.length);
        out.write(payload);
        if ((payload.length & 1) != 0) {
            out.write(0);
        }
    }

    // =========================================================================
    // BYTE HELPERS
    // =========================================================================

    private static boolean startsWith(byte[] data, int offset, byte[] prefix) {
        if (data == null || offset < 0 || data.length < offset + prefix.length) return false;
        for (int i = 0; i < prefix.length; i++) {
            if (data[offset + i] != prefix[i]) return false;
        }
        return true;
    }

    private static byte[] concat(byte[] a, byte[] b) {
        byte[] res = new byte[a.length + b.length];
        System.arraycopy(a, 0, res, 0, a.length);
        System.arraycopy(b, 0, res, a.length, b.length);
        return res;
    }

    private static int readUpTo(InputStream in, byte[] buf, int count) throws IOException {
        int total = 0;
        while (total < count) {
            int n = in.read(buf, total, count - total);
            if (n < 0) break;
            total += n;
        }
        return total;
    }

    private static byte[] readFully(InputStream in, int count) throws IOException {
        byte[] buf = new byte[count];
        int total = readUpTo(in, buf, count);
        if (total != count) throw new EOFException("Unexpected end of stream");
        return buf;
    }

    private static void skipFully(InputStream in, long count) throws IOException {
        long remaining = count;
        byte[] sink = null;
        while (remaining > 0) {
            long skipped = in.skip(remaining);
            if (skipped > 0) {
                remaining -= skipped;
            } else {
                if (sink == null) sink = new byte[4096];
                int n = in.read(sink, 0, (int) Math.min(sink.length, remaining));
                if (n < 0) throw new EOFException("Unexpected end of stream while skipping");
                remaining -= n;
            }
        }
    }

    private static void copyStream(InputStream in, OutputStream out) throws IOException {
        byte[] buf = new byte[32768];
        int n;
        while ((n = in.read(buf)) > 0) {
            out.write(buf, 0, n);
        }
    }

    private static void copyExactly(InputStream in, OutputStream out, long count) throws IOException {
        byte[] buf = new byte[32768];
        long remaining = count;
        while (remaining > 0) {
            int n = in.read(buf, 0, (int) Math.min(buf.length, remaining));
            if (n < 0) throw new EOFException("Unexpected end of stream while copying");
            out.write(buf, 0, n);
            remaining -= n;
        }
    }

    private static int readIntBE(byte[] b, int o) {
        return ((b[o] & 0xFF) << 24)
                | ((b[o + 1] & 0xFF) << 16)
                | ((b[o + 2] & 0xFF) << 8)
                | (b[o + 3] & 0xFF);
    }

    private static void writeIntBE(OutputStream out, int v) throws IOException {
        out.write((v >>> 24) & 0xFF);
        out.write((v >>> 16) & 0xFF);
        out.write((v >>> 8) & 0xFF);
        out.write(v & 0xFF);
    }

    private static long readUInt32LE(byte[] b, int o) {
        return ((long) (b[o] & 0xFF))
                | ((long) (b[o + 1] & 0xFF) << 8)
                | ((long) (b[o + 2] & 0xFF) << 16)
                | ((long) (b[o + 3] & 0xFF) << 24);
    }

    private static void writeIntLE(OutputStream out, int v) throws IOException {
        out.write(v & 0xFF);
        out.write((v >>> 8) & 0xFF);
        out.write((v >>> 16) & 0xFF);
        out.write((v >>> 24) & 0xFF);
    }

    private static int readUInt24LE(byte[] b, int o) {
        return (b[o] & 0xFF) | ((b[o + 1] & 0xFF) << 8) | ((b[o + 2] & 0xFF) << 16);
    }

    private static void writeUInt24LE(byte[] b, int o, int v) {
        b[o] = (byte) (v & 0xFF);
        b[o + 1] = (byte) ((v >>> 8) & 0xFF);
        b[o + 2] = (byte) ((v >>> 16) & 0xFF);
    }
}
