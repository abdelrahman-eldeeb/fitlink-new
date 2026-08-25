package com.example.fitlink.qr.service;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.util.Map;

/**
 * Draws a credential as a PNG.
 *
 * <p>Server-side deliberately. The alternative — hand the token to the browser
 * and let JavaScript render it — puts a live credential in page memory, where
 * any injected script can read it and any logging or error reporter can capture
 * it. Here the token is decrypted, drawn, and dropped inside one method call,
 * and no endpoint ever returns it as text.
 *
 * <p>What goes in the image is a short verification URL and nothing else, so any
 * phone's camera app can open it. The URL's only variable part is the opaque
 * token; there is no booking id, no amount, no name to read off a photograph.
 */
@Service
public class QrImageService {

    /** Error correction M — about 15% of the code can be damaged and still
     *  read. L would make a slightly smaller image that fails on a scuffed
     *  phone screen; H is denser than a screen at arm's length can resolve. */
    private static final ErrorCorrectionLevel ERROR_CORRECTION = ErrorCorrectionLevel.M;

    private static final int DEFAULT_SIZE_PX = 320;
    private static final int MIN_SIZE_PX = 160;
    private static final int MAX_SIZE_PX = 1024;

    @Value("${fitlink.frontend.base-url}")
    private String frontendBaseUrl;

    /** Where a scanned code sends the camera. */
    public String verificationUrl(String rawToken) {
        return frontendBaseUrl.replaceAll("/+$", "") + "/qr/" + rawToken;
    }

    public byte[] pngFor(String rawToken, Integer requestedSize) {
        int size = requestedSize == null ? DEFAULT_SIZE_PX
                : Math.clamp(requestedSize, MIN_SIZE_PX, MAX_SIZE_PX);
        try {
            BitMatrix matrix = new QRCodeWriter().encode(
                    verificationUrl(rawToken), BarcodeFormat.QR_CODE, size, size,
                    Map.of(EncodeHintType.ERROR_CORRECTION, ERROR_CORRECTION,
                           EncodeHintType.MARGIN, 1));
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            MatrixToImageWriter.writeToStream(matrix, "PNG", out);
            return out.toByteArray();
        } catch (Exception e) {
            // No token in the message — this method's only argument is a
            // credential, and exception text has a way of reaching logs.
            throw new IllegalStateException("Failed to render QR image.");
        }
    }
}
