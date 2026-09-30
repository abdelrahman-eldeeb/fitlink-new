package com.example.fitlink.file.service;

import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.validation.StoredDocumentPolicy;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import static com.example.fitlink.file.service.TestImages.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Photo metadata (GPS above all) never reaches storage; the pixels are untouched. */
class ImageMetadataStripperTest {

    private static byte[] strip(String type, byte[] data) {
        return ImageMetadataStripper.strip(type, data, "Photo");
    }

    @Test
    @DisplayName("JPEG: EXIF, IPTC and comments go; JFIF, frame and scan data stay byte for byte")
    void jpegStripped() {
        byte[] in = jpegWithMetadata(1);
        byte[] out = strip("image/jpeg", in);

        assertThat(contains(out, SECRET)).isFalse();
        assertThat(contains(out, "Exif")).isFalse();                    // orientation 1: nothing to keep
        assertThat(contains(out, "JFIF")).isTrue();
        byte[] scan = Arrays.copyOfRange(in, indexOf(in, (byte) 0xC0) - 1, in.length);
        byte[] outScan = Arrays.copyOfRange(out, indexOf(out, (byte) 0xC0) - 1, out.length);
        assertThat(outScan).isEqualTo(scan);
        // Still an image StoredDocumentPolicy accepts.
        StoredDocumentPolicy.validate(dataUrl("image/jpeg", out), "Photo");
    }

    @Test
    @DisplayName("JPEG: a phone's portrait orientation survives as the only EXIF field")
    void jpegOrientationKept() {
        byte[] out = strip("image/jpeg", jpegWithMetadata(6));

        assertThat(contains(out, SECRET)).isFalse();
        int exif = new String(out, StandardCharsets.ISO_8859_1).indexOf("Exif");
        assertThat(exif).isPositive();
        assertThat(out[exif - 4] & 0xFF).isEqualTo(0xFF);
        assertThat(out[exif - 3] & 0xFF).isEqualTo(0xE1);
        // big-endian TIFF, one IFD entry: tag 0x0112, SHORT, value 6
        assertThat(Arrays.copyOfRange(out, exif + 16, exif + 26))
                .containsExactly(0x01, 0x12, 0, 3, 0, 0, 0, 1, 0, 6);
    }

    @Test
    @DisplayName("PNG: text and eXIf chunks go; IHDR, IDAT and IEND stay")
    void pngStripped() {
        byte[] out = strip("image/png", pngWithMetadata());

        assertThat(contains(out, SECRET)).isFalse();
        assertThat(contains(out, "tEXt")).isFalse();
        assertThat(contains(out, "eXIf")).isFalse();
        assertThat(contains(out, "IHDR")).isTrue();
        assertThat(contains(out, "IDAT")).isTrue();
        assertThat(contains(out, "IEND")).isTrue();
        StoredDocumentPolicy.validate(dataUrl("image/png", out), "Photo");
    }

    @Test
    @DisplayName("WebP: EXIF and XMP chunks go, the header stops announcing them, RIFF size is right")
    void webpStripped() {
        byte[] out = strip("image/webp", webpWithMetadata());

        assertThat(contains(out, SECRET)).isFalse();
        assertThat(contains(out, "VP8L")).isTrue();
        int riffSize = (out[4] & 0xFF) | (out[5] & 0xFF) << 8 | (out[6] & 0xFF) << 16 | (out[7] & 0xFF) << 24;
        assertThat(riffSize).isEqualTo(out.length - 8);
        // VP8X flags byte: EXIF (0x08) and XMP (0x04) cleared, alpha (0x10) kept
        assertThat(out[20] & 0xFF).isEqualTo(0x10);
        StoredDocumentPolicy.validate(dataUrl("image/webp", out), "Photo");
    }

    @Test
    @DisplayName("a JPEG whose segments cannot be followed is refused, not stored with its metadata")
    void truncatedJpegRefused() {
        byte[] in = jpegWithMetadata(1);
        byte[] cut = Arrays.copyOf(in, 30);
        assertThatThrownBy(() -> strip("image/jpeg", cut)).isInstanceOf(ConflictException.class);
    }

    @Test
    @DisplayName("PDFs pass through untouched")
    void pdfUntouched() {
        byte[] pdf = pdf();
        assertThat(ImageMetadataStripper.strip("application/pdf", pdf, "Doc")).isSameAs(pdf);
    }

    @Test
    @DisplayName("JPEG: whatever a phone appends after end-of-image (motion photo, gain map) is dropped")
    void jpegTrailerDropped() {
        byte[] out = strip("image/jpeg", concat(jpegWithMetadata(1), ascii("ftypmp42 MotionPhoto " + SECRET)));
        assertThat(contains(out, SECRET)).isFalse();
        assertThat(out[out.length - 2] & 0xFF).isEqualTo(0xFF);
        assertThat(out[out.length - 1] & 0xFF).isEqualTo(0xD9);
    }

    @Test
    @DisplayName("JPEG: APP2 is kept only as an ICC colour profile; the MPF index of appended images goes")
    void jpegApp2OnlyIcc() {
        byte[] base = jpegWithMetadata(1);
        byte[] withApp2 = concat(Arrays.copyOf(base, 20),
                segment(0xE2, concat(ascii("ICC_PROFILE\0"), new byte[]{1, 1, 'c', 'o', 'l', 'o', 'u', 'r'})),
                segment(0xE2, ascii("MPF\0" + SECRET)),
                Arrays.copyOfRange(base, 20, base.length));
        byte[] out = strip("image/jpeg", withApp2);
        assertThat(contains(out, SECRET)).isFalse();
        assertThat(contains(out, "ICC_PROFILE")).isTrue();
    }

    @Test
    @DisplayName("JPEG: metadata between the scans of a progressive image is dropped too")
    void jpegMetadataBetweenScans() {
        byte[] base = jpegWithMetadata(1);
        byte[] secondScan = {(byte) 0xFF, (byte) 0xDA, 0, 12, 3, 1, 0, 2, 0x11, 3, 0x11, 0, 0x3F, 0,
                0x77, (byte) 0xFF, 0x00, (byte) 0xFF, (byte) 0xD0, 0x66, (byte) 0xFF, (byte) 0xD9};
        byte[] progressive = concat(Arrays.copyOf(base, base.length - 2),
                segment(0xE1, ascii("Exif\0\0" + SECRET)), secondScan);
        byte[] out = strip("image/jpeg", progressive);
        assertThat(contains(out, SECRET)).isFalse();
        // both scans survive, including the escaped FF 00 and the restart marker
        byte[] tail = Arrays.copyOfRange(out, out.length - secondScan.length, out.length);
        assertThat(tail).isEqualTo(secondScan);
    }

    @Test
    @DisplayName("WebP: a file of thousands of VP8X headers is refused at once, not processed for minutes")
    void manyVp8xRefusedQuickly() {
        int n = 100_000;
        byte[] riff = new byte[12 + n * 18];
        System.arraycopy(ascii("RIFF"), 0, riff, 0, 4);
        int size = riff.length - 8;
        riff[4] = (byte) size; riff[5] = (byte) (size >> 8); riff[6] = (byte) (size >> 16); riff[7] = (byte) (size >> 24);
        System.arraycopy(ascii("WEBP"), 0, riff, 8, 4);
        for (int c = 0; c < n; c++) {
            int at = 12 + c * 18;
            System.arraycopy(ascii("VP8X"), 0, riff, at, 4);
            riff[at + 4] = 10;
        }
        long start = System.nanoTime();
        assertThatThrownBy(() -> strip("image/webp", riff)).isInstanceOf(ConflictException.class);
        assertThat(java.time.Duration.ofNanos(System.nanoTime() - start)).isLessThan(java.time.Duration.ofSeconds(1));
    }

    private static byte[] ascii(String s) {
        return s.getBytes(StandardCharsets.ISO_8859_1);
    }

    private static byte[] segment(int marker, byte[] payload) {
        int length = payload.length + 2;
        return concat(new byte[]{(byte) 0xFF, (byte) marker, (byte) (length >> 8), (byte) length}, payload);
    }

    private static byte[] concat(byte[]... parts) {
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
        for (byte[] p : parts) o.writeBytes(p);
        return o.toByteArray();
    }

    private static int indexOf(byte[] data, byte markerSecondByte) {
        for (int i = 0; i + 1 < data.length; i++) {
            if ((data[i] & 0xFF) == 0xFF && data[i + 1] == markerSecondByte) return i + 1;
        }
        return -1;
    }
}
