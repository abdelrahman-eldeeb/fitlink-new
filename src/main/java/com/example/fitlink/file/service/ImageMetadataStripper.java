package com.example.fitlink.file.service;

import com.example.fitlink.common.exception.ConflictException;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

/**
 * Removes the metadata a photo carries about where and how it was taken.
 *
 * <p>A phone photo's EXIF block holds the GPS position it was taken at. For a
 * client's progress photo or a coach's portfolio shot that is somebody's home
 * address, handed to everyone the picture is shown to (FILE_SECURITY §4).
 *
 * <h2>Why the bytes are edited, not re-encoded</h2>
 * Decoding and re-encoding would also strip everything, but it costs a JPEG
 * generation of quality, needs the whole image decoded in memory (the
 * decompression-bomb risk StoredDocumentPolicy bounds but does not remove), and
 * Java cannot encode WebP at all. Metadata lives in separate, well-delimited
 * segments in all three formats, so they are dropped and the pixel data is
 * copied untouched.
 *
 * <h2>The one field kept</h2>
 * JPEG orientation. Phones store a portrait photo as landscape pixels plus an
 * orientation tag, and browsers rotate by the tag — so dropping it turns every
 * portrait upload sideways. When the original had a non-default orientation, a
 * minimal EXIF block holding only that tag is written back.
 *
 * <p>Input has already passed {@code StoredDocumentPolicy}. A file whose
 * structure cannot be followed is refused rather than stored with its metadata.
 */
public final class ImageMetadataStripper {

    private ImageMetadataStripper() {}

    public static byte[] strip(String contentType, byte[] data, String fieldName) {
        try {
            return switch (contentType) {
                case "image/jpeg" -> jpeg(data);
                case "image/png" -> png(data);
                case "image/webp" -> webp(data);
                default -> data;
            };
        } catch (IndexOutOfBoundsException | IllegalArgumentException e) {
            throw new ConflictException(fieldName + " could not be read as a "
                    + contentType + " image. Save it again from a photo app and retry.");
        }
    }

    // ── JPEG ─────────────────────────────────────────────────────────────

    /**
     * One forward pass over the whole file, not just the header: a progressive
     * JPEG has several scans with segments between them, and phones append
     * whole second files after the end-of-image marker (MPF preview images, HDR
     * gain maps, Pixel motion-photo videos) that carry their own EXIF and XMP.
     * Everything after EOI is dropped; so is every metadata segment wherever
     * it sits.
     */
    private static byte[] jpeg(byte[] d) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(d.length);
        out.write(0xFF);
        out.write(0xD8);
        int orientation = 1;
        int afterApp0 = -1;
        int i = 2;
        while (i < d.length) {
            if ((d[i] & 0xFF) != 0xFF) throw new IllegalArgumentException("marker expected");
            int marker = d[i + 1] & 0xFF;
            if (marker == 0xFF) { i++; continue; }          // fill byte
            if (marker == 0xD9) {                           // end of image; a trailer after it is dropped
                out.write(0xFF);
                out.write(0xD9);
                break;
            }
            int length = ((d[i + 2] & 0xFF) << 8) | (d[i + 3] & 0xFF);
            if (length < 2) throw new IllegalArgumentException("bad segment length");
            int end = i + 2 + length;
            if (end > d.length) throw new IllegalArgumentException("truncated segment");

            if (marker == 0xE1 && orientation == 1) orientation = exifOrientation(d, i + 4, length - 2);
            if (keepsJpegSegment(marker, d, i + 4, length - 2)) {
                out.write(d, i, end - i);
                if (marker == 0xE0 && afterApp0 < 0) afterApp0 = out.size();
            }
            i = end;

            if (marker == 0xDA) {
                // Entropy-coded data runs to the next real marker: FF 00 is an
                // escaped data byte and FF D0-D7 are restart markers inside it.
                int j = i;
                while (j + 1 < d.length) {
                    if ((d[j] & 0xFF) == 0xFF) {
                        int next = d[j + 1] & 0xFF;
                        if (next != 0x00 && (next < 0xD0 || next > 0xD7)) break;
                    }
                    j++;
                }
                if (j + 1 >= d.length) j = d.length;         // no EOI: keep what there is
                out.write(d, i, j - i);
                i = j;
            }
        }
        return withOrientation(out.toByteArray(), afterApp0, orientation);
    }

    /**
     * Kept: every non-APP segment (frame, tables, scans), APP0 (JFIF), APP14
     * (Adobe colour transform), and APP2 only when it is an ICC colour profile —
     * APP2 also carries MPF, the index of the extra images a phone appends.
     * Dropped: every other APPn (EXIF, XMP, Photoshop IPTC, maker notes) and
     * comments.
     */
    private static boolean keepsJpegSegment(int marker, byte[] d, int payload, int payloadLength) {
        if (marker == 0xFE) return false;
        if (marker < 0xE0 || marker > 0xEF) return true;
        if (marker == 0xE0 || marker == 0xEE) return true;
        return marker == 0xE2 && payloadLength >= 12
                && "ICC_PROFILE\0".equals(new String(d, payload, 12, StandardCharsets.ISO_8859_1));
    }

    private static byte[] withOrientation(byte[] stripped, int afterApp0, int orientation) {
        if (orientation < 2 || orientation > 8) return stripped;
        ByteArrayOutputStream out = new ByteArrayOutputStream(stripped.length + 36);
        int insertAt = afterApp0 > 0 ? afterApp0 : 2;
        out.write(stripped, 0, insertAt);
        out.writeBytes(new byte[]{
                (byte) 0xFF, (byte) 0xE1, 0, 34,                        // APP1, length 34
                'E', 'x', 'i', 'f', 0, 0,
                'M', 'M', 0, 42, 0, 0, 0, 8,                            // big-endian TIFF, IFD0 at 8
                0, 1,                                                   // one entry
                0x01, 0x12, 0, 3, 0, 0, 0, 1,                           // Orientation, SHORT, count 1
                0, (byte) orientation, 0, 0,
                0, 0, 0, 0});                                           // no next IFD
        out.write(stripped, insertAt, stripped.length - insertAt);
        return out.toByteArray();
    }

    /** The IFD0 orientation tag of an APP1 EXIF payload, or 1 when absent.
     *  A malformed EXIF block is being thrown away anyway, so it costs the
     *  orientation, not the upload. */
    private static int exifOrientation(byte[] d, int start, int length) {
        try {
            return readOrientation(d, start, length);
        } catch (IndexOutOfBoundsException e) {
            return 1;
        }
    }

    private static int readOrientation(byte[] d, int start, int length) {
        if (length < 14 || !"Exif".equals(new String(d, start, 4, StandardCharsets.ISO_8859_1))) return 1;
        int tiff = start + 6;
        int limit = start + length;
        boolean little = d[tiff] == 'I';
        int ifd = tiff + read32(d, tiff + 4, little);
        if (ifd < tiff || ifd + 2 > limit) return 1;
        int entries = read16(d, ifd, little);
        for (int e = 0; e < entries; e++) {
            int entry = ifd + 2 + e * 12;
            if (entry + 12 > limit) return 1;
            if (read16(d, entry, little) == 0x0112) {
                int value = read16(d, entry + 8, little);
                return value >= 1 && value <= 8 ? value : 1;
            }
        }
        return 1;
    }

    private static int read16(byte[] d, int at, boolean little) {
        return little ? (d[at] & 0xFF) | ((d[at + 1] & 0xFF) << 8)
                : ((d[at] & 0xFF) << 8) | (d[at + 1] & 0xFF);
    }

    private static int read32(byte[] d, int at, boolean little) {
        return little
                ? (d[at] & 0xFF) | ((d[at + 1] & 0xFF) << 8) | ((d[at + 2] & 0xFF) << 16) | ((d[at + 3] & 0xFF) << 24)
                : ((d[at] & 0xFF) << 24) | ((d[at + 1] & 0xFF) << 16) | ((d[at + 2] & 0xFF) << 8) | (d[at + 3] & 0xFF);
    }

    // ── PNG ──────────────────────────────────────────────────────────────

    private static byte[] png(byte[] d) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(d.length);
        out.write(d, 0, 8);
        int i = 8;
        while (i < d.length) {
            int length = read32(d, i, false);
            if (length < 0) throw new IllegalArgumentException("bad chunk length");
            int end = i + 12 + length;
            if (end > d.length) throw new IllegalArgumentException("truncated chunk");
            String type = new String(d, i + 4, 4, StandardCharsets.ISO_8859_1);
            // Text chunks carry authoring tools and anything else a writer
            // chose to put there; eXIf is EXIF, GPS included.
            boolean drop = type.equals("eXIf") || type.equals("tEXt") || type.equals("zTXt")
                    || type.equals("iTXt") || type.equals("tIME");
            if (!drop) out.write(d, i, end - i);
            i = end;
            if (type.equals("IEND")) break;
        }
        return out.toByteArray();
    }

    // ── WebP ─────────────────────────────────────────────────────────────

    private static byte[] webp(byte[] d) {
        ByteArrayOutputStream body = new ByteArrayOutputStream(d.length);
        int flagsAt = -1;
        int count = 0;
        int i = 12;
        while (i + 8 <= d.length) {
            count++;
            String fourcc = new String(d, i, 4, StandardCharsets.ISO_8859_1);
            int size = read32(d, i + 4, true);
            if (size < 0) throw new IllegalArgumentException("bad chunk size");
            int end = i + 8 + size + (size & 1);
            if (end > d.length) {
                if (i + 8 + size == d.length) end = d.length;       // unpadded final chunk
                else throw new IllegalArgumentException("truncated chunk");
            }
            if (fourcc.equals("VP8X")) {
                // The extended header is the first chunk or not there at all.
                // Accepting more than one is how a crafted file used to make
                // this loop quadratic.
                if (count != 1 || size < 10) throw new IllegalArgumentException("misplaced VP8X");
                flagsAt = body.size() + 8;
            }
            if (!fourcc.equals("EXIF") && !fourcc.equals("XMP ")) body.write(d, i, end - i);
            i = end;
        }
        byte[] chunks = body.toByteArray();
        // The extended header announces which chunks follow; it must stop
        // announcing the two just removed.
        if (flagsAt >= 0) chunks[flagsAt] &= (byte) ~0x0C;
        int riffSize = 4 + chunks.length;
        ByteArrayOutputStream out = new ByteArrayOutputStream(8 + riffSize);
        out.writeBytes(new byte[]{'R', 'I', 'F', 'F',
                (byte) riffSize, (byte) (riffSize >> 8), (byte) (riffSize >> 16), (byte) (riffSize >> 24),
                'W', 'E', 'B', 'P'});
        out.writeBytes(chunks);
        return out.toByteArray();
    }
}
