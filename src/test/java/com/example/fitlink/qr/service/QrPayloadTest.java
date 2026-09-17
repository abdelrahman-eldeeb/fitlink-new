package com.example.fitlink.qr.service;

import com.google.zxing.BinaryBitmap;
import com.google.zxing.client.j2se.BufferedImageLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import javax.imageio.ImageIO;
import java.io.ByteArrayInputStream;
import java.util.Base64;
import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * What the picture says, and what the server will accept back.
 *
 * <p>The image test decodes a real PNG rather than checking the string handed
 * to the encoder, because "an external camera sees no link" is a claim about
 * the picture.
 */
class QrPayloadTest {

    private static final String KEY =
            Base64.getEncoder().encodeToString("0123456789abcdef0123456789abcdef".getBytes());

    private static QrTokenService tokens() {
        QrTokenService service = new QrTokenService(KEY);
        service.init();
        return service;
    }

    @Test
    @DisplayName("the image decodes to the opaque payload — no URL for a camera app to open")
    void imageCarriesPayloadNotUrl() throws Exception {
        String token = tokens().mint();

        byte[] png = new QrImageService().pngFor(token, 320);
        var image = ImageIO.read(new ByteArrayInputStream(png));
        String decoded = new QRCodeReader().decode(new BinaryBitmap(
                new HybridBinarizer(new BufferedImageLuminanceSource(image))),
                // An exact generated image, not a photo. Without this hint the
                // general-purpose locator misses the finder patterns in some
                // tokens' images at a one-module margin — a flaky test, not an
                // unreadable code (on screen the card adds a wide white border).
                java.util.Map.of(com.google.zxing.DecodeHintType.PURE_BARCODE, Boolean.TRUE)).getText();

        assertThat(decoded).isEqualTo("FITLINK:REDEEM:v1:" + token);
        assertThat(decoded).doesNotContainIgnoringCase("http").doesNotContain("://").doesNotContain("www.");
    }

    @Test
    @DisplayName("five hundred different tokens' images all decode — the reader is not luck")
    void everyImageDecodes() throws Exception {
        QrTokenService service = tokens();
        QrImageService images = new QrImageService();
        for (int i = 0; i < 500; i++) {
            String token = service.mint();
            var image = ImageIO.read(new ByteArrayInputStream(images.pngFor(token, 320)));
            String decoded = new QRCodeReader().decode(new BinaryBitmap(
                    new HybridBinarizer(new BufferedImageLuminanceSource(image))),
                    java.util.Map.of(com.google.zxing.DecodeHintType.PURE_BARCODE, Boolean.TRUE)).getText();
            assertThat(decoded).isEqualTo(QrPayload.of(token));
        }
    }

    @Test
    @DisplayName("the token inside comes back out unchanged")
    void roundTrips() {
        String token = tokens().mint();
        assertThat(QrPayload.tokenFrom(QrPayload.of(token))).isEqualTo(token);
        // Cameras sometimes hand back a trailing newline.
        assertThat(QrPayload.tokenFrom(QrPayload.of(token) + "\n")).isEqualTo(token);
    }

    @Test
    @DisplayName("a thousand payloads, a thousand different tokens, all the same shape")
    void tokensAreRandomAndUniform() {
        QrTokenService service = tokens();
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 1000; i++) {
            String payload = QrPayload.of(service.mint());
            assertThat(payload).matches("FITLINK:REDEEM:v1:v1\\.[A-Za-z0-9_-]{43}\\.[A-Za-z0-9_-]{22}");
            seen.add(payload);
        }
        assertThat(seen).hasSize(1000);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
            // The bare token — what the old URL carried.
            "v1.AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA.AAAAAAAAAAAAAAAAAAAAAA",
            // The old URL itself.
            "http://localhost:5173/qr/v1.AAAA.BBBB",
            "https://fitlink.app/qr/v1.AAAA.BBBB",
            // Near misses on the envelope.
            "FITLINK:REDEEM:v1:",
            "fitlink:redeem:v1:v1.AAAA.BBBB",
            "FITLINK:REDEEM:v2:v1.AAAA.BBBB",
            "FITLINK:PAY:v1:v1.AAAA.BBBB",
            // Somebody else's QR.
            "WIFI:S:gym-guest;T:WPA;P:hunter2;;",
    })
    @DisplayName("anything that is not a FitLink redemption payload yields no token")
    void refusesEverythingElse(String scanned) {
        assertThat(QrPayload.tokenFrom(scanned)).isNull();
    }

    @Test
    @DisplayName("an overlong payload is refused before anything looks inside it")
    void refusesOverlong() {
        assertThat(QrPayload.tokenFrom(QrPayload.PREFIX + "x".repeat(300))).isNull();
    }
}
