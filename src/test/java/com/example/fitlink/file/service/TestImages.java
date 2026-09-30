package com.example.fitlink.file.service;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.zip.CRC32;

/**
 * Small, structurally real images carrying metadata that must not survive an
 * upload. Each hides {@link #SECRET} in every metadata block it has, so a test
 * can assert on one string: if it is anywhere in the output, something leaked.
 */
public final class TestImages {

    private TestImages() {}

    /** Stands in for GPS coordinates, a camera serial, an author's name. */
    public static final String SECRET = "GPS-31.2001N-29.9187E";

    /** A 1x1 JPEG with an EXIF block (orientation + secret), Photoshop IPTC and a comment. */
    public static byte[] jpegWithMetadata(int orientation) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        o.writeBytes(new byte[]{(byte) 0xFF, (byte) 0xD8});
        // APP0 JFIF
        o.writeBytes(new byte[]{(byte) 0xFF, (byte) 0xE0, 0, 16, 'J', 'F', 'I', 'F', 0, 1, 1, 0, 0, 1, 0, 1, 0, 0});
        // APP1 EXIF: little-endian this time, the other byte order from the one written back
        ByteArrayOutputStream exif = new ByteArrayOutputStream();
        exif.writeBytes(new byte[]{'E', 'x', 'i', 'f', 0, 0,
                'I', 'I', 42, 0, 8, 0, 0, 0,
                2, 0,
                0x12, 0x01, 3, 0, 1, 0, 0, 0, (byte) orientation, 0, 0, 0,
                0x25, (byte) 0x88, 4, 0, 1, 0, 0, 0, 38, 0, 0, 0,
                0, 0, 0, 0});
        exif.writeBytes(SECRET.getBytes(StandardCharsets.US_ASCII));
        segment(o, 0xE1, exif.toByteArray());
        segment(o, 0xED, ("Photoshop 3.0\0" + SECRET).getBytes(StandardCharsets.US_ASCII));
        segment(o, 0xFE, SECRET.getBytes(StandardCharsets.US_ASCII));
        // SOF0: 8-bit, 1x1, three components
        o.writeBytes(new byte[]{(byte) 0xFF, (byte) 0xC0, 0, 17, 8, 0, 1, 0, 1, 3,
                1, 0x22, 0, 2, 0x11, 1, 3, 0x11, 1});
        // SOS, a little scan data, EOI
        o.writeBytes(new byte[]{(byte) 0xFF, (byte) 0xDA, 0, 12, 3, 1, 0, 2, 0x11, 3, 0x11, 0, 0x3F, 0,
                0x12, 0x34, 0x56, (byte) 0xFF, (byte) 0xD9});
        return o.toByteArray();
    }

    /** A 1x1 PNG with a tEXt comment and an eXIf chunk, both carrying the secret. */
    public static byte[] pngWithMetadata() {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        o.writeBytes(new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A});
        chunk(o, "IHDR", new byte[]{0, 0, 0, 1, 0, 0, 0, 1, 8, 2, 0, 0, 0});
        chunk(o, "tEXt", ("Comment\0" + SECRET).getBytes(StandardCharsets.ISO_8859_1));
        chunk(o, "eXIf", ("MM\0*" + SECRET).getBytes(StandardCharsets.ISO_8859_1));
        chunk(o, "IDAT", new byte[]{0x78, (byte) 0x9C, 0x63, 0x60, 0x60, 0x60, 0, 0, 0, 4, 0, 1});
        chunk(o, "IEND", new byte[0]);
        return o.toByteArray();
    }

    /** An extended WebP announcing EXIF and XMP, and carrying both. */
    public static byte[] webpWithMetadata() {
        ByteArrayOutputStream chunks = new ByteArrayOutputStream();
        riffChunk(chunks, "VP8X", new byte[]{0x0C | 0x10, 0, 0, 0, 0, 0, 0, 0, 0, 0});
        riffChunk(chunks, "VP8L", new byte[]{0x2F, 0, 0, 0, 0});          // odd size: padded
        riffChunk(chunks, "EXIF", ("MM\0*" + SECRET).getBytes(StandardCharsets.ISO_8859_1));
        riffChunk(chunks, "XMP ", ("<x:xmpmeta>" + SECRET + "</x:xmpmeta>").getBytes(StandardCharsets.ISO_8859_1));
        byte[] body = chunks.toByteArray();
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        int size = 4 + body.length;
        o.writeBytes(new byte[]{'R', 'I', 'F', 'F', (byte) size, (byte) (size >> 8), (byte) (size >> 16),
                (byte) (size >> 24), 'W', 'E', 'B', 'P'});
        o.writeBytes(body);
        return o.toByteArray();
    }

    /** A minimal well-formed PDF, as far as StoredDocumentPolicy looks. */
    public static byte[] pdf() {
        return "%PDF-1.4\n1 0 obj<<>>endobj\ntrailer<<>>\n%%EOF\n".getBytes(StandardCharsets.US_ASCII);
    }

    public static String dataUrl(String type, byte[] bytes) {
        return "data:" + type + ";base64," + Base64.getEncoder().encodeToString(bytes);
    }

    public static boolean contains(byte[] haystack, String needle) {
        return new String(haystack, StandardCharsets.ISO_8859_1).contains(needle);
    }

    private static void segment(ByteArrayOutputStream o, int marker, byte[] payload) {
        int length = payload.length + 2;
        o.writeBytes(new byte[]{(byte) 0xFF, (byte) marker, (byte) (length >> 8), (byte) length});
        o.writeBytes(payload);
    }

    private static void chunk(ByteArrayOutputStream o, String type, byte[] data) {
        byte[] t = type.getBytes(StandardCharsets.ISO_8859_1);
        o.writeBytes(new byte[]{(byte) (data.length >> 24), (byte) (data.length >> 16),
                (byte) (data.length >> 8), (byte) data.length});
        o.writeBytes(t);
        o.writeBytes(data);
        CRC32 crc = new CRC32();
        crc.update(t);
        crc.update(data);
        long c = crc.getValue();
        o.writeBytes(new byte[]{(byte) (c >> 24), (byte) (c >> 16), (byte) (c >> 8), (byte) c});
    }

    private static void riffChunk(ByteArrayOutputStream o, String fourcc, byte[] data) {
        o.writeBytes(fourcc.getBytes(StandardCharsets.ISO_8859_1));
        int n = data.length;
        o.writeBytes(new byte[]{(byte) n, (byte) (n >> 8), (byte) (n >> 16), (byte) (n >> 24)});
        o.writeBytes(data);
        if ((n & 1) == 1) o.write(0);
    }
}
