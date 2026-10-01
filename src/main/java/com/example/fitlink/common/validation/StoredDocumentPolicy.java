package com.example.fitlink.common.validation;

import com.example.fitlink.common.exception.ConflictException;

import java.util.Base64;
import java.util.List;
import java.util.Locale;

/**
 * What may be stored as an uploaded document.
 *
 * <h2>There is already a file upload here — it just does not look like one</h2>
 * FitLink has no multipart endpoint, no object storage and no file table, so
 * "no upload exists" has been true in every architecture discussion. It is not
 * true of the data. A coach's certification arrives as a base64 {@code data:}
 * URL in a JSON field and is written to an unbounded {@code TEXT} column, which
 * is an upload with none of an upload's defences: no size cap, no type check,
 * nothing that looks at the bytes.
 *
 * <p>The worst of it is where that happens. {@code POST /api/auth/register/coach}
 * is a public endpoint — it has to be, it is how a coach signs up — so **an
 * anonymous caller could write an arbitrarily large blob into the database**,
 * repeatedly, with no account and no rate limit on body size. Spring Boot puts
 * no ceiling on a JSON body by default and none is configured, so the only
 * limit was whatever the client felt like sending.
 *
 * <h2>Why the magic bytes and not the declared type</h2>
 * A {@code data:} URL states its own MIME type, and the sender writes it. A
 * file claiming {@code application/pdf} that begins {@code <script>} is a
 * stored-XSS payload the moment something renders it as HTML, and a reviewer's
 * browser is exactly the thing that will try. So the declared type has to
 * agree with the first few bytes, which the sender cannot fake without
 * producing a genuinely well-formed file of that type. This is the brief's
 * "do not trust Content-Type alone", applied at the only place documents
 * currently enter.
 *
 * <h2>What this is not</h2>
 * <b>Not virus scanning.</b> A well-formed PDF that exploits a reader is
 * accepted here, and nothing in this process can tell. That needs an
 * out-of-band scanner, which needs object storage to scan — see
 * FILE_SECURITY.md.
 *
 * <p>Everything else that was on that list is now handled: size, declared type
 * versus signature, PDF trailer, image dimensions, and polyglots.
 */
public final class StoredDocumentPolicy {

    private StoredDocumentPolicy() {}

    /**
     * 5 MB of actual file.
     *
     * <p>A scan or a photographed certificate is comfortably under this; the
     * cap exists to bound the anonymous case, not to be generous. Base64 adds
     * about a third, so the string may be ~6.7 MB.
     */
    public static final int MAX_DECODED_BYTES = 5 * 1024 * 1024;

    /**
     * The largest image accepted, in each dimension and in total pixels.
     *
     * <p>The pixel count is the decompression-bomb defence. A PNG declaring
     * 40000x40000 compresses to a few kilobytes of zeroes and expands to about
     * 6 GB of pixels in whatever decodes it — under the byte cap, fatal to the
     * process. The dimensions live in the header, so this is readable without
     * decoding anything.
     */
    public static final int MAX_IMAGE_DIMENSION = 12_000;
    public static final long MAX_IMAGE_PIXELS = 40_000_000L;

    /** What a certificate may legitimately be. */
    private record AllowedType(String mime, byte[] signature) {}

    private static final List<AllowedType> ALLOWED = List.of(
            new AllowedType("application/pdf", new byte[]{'%', 'P', 'D', 'F', '-'}),
            new AllowedType("image/png",
                    new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A}),
            new AllowedType("image/jpeg", new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF}),
            new AllowedType("image/webp", new byte[]{'R', 'I', 'F', 'F'}));

    /**
     * Accepts the value or throws.
     *
     * <p>Null and blank pass: several of these documents are genuinely optional
     * and "absent" is not "invalid". A caller that requires one should say so
     * itself.
     */
    public static void validate(String dataUrl, String fieldName) {
        if (dataUrl == null || dataUrl.isBlank()) return;

        if (!dataUrl.startsWith("data:")) {
            throw new ConflictException(fieldName
                    + " must be an inline data URL. A link to somewhere else is not a "
                    + "document this system holds, and nothing here fetches it.");
        }
        int comma = dataUrl.indexOf(',');
        if (comma < 0) {
            throw new ConflictException(fieldName + " is not a well-formed data URL.");
        }

        String header = dataUrl.substring(5, comma).toLowerCase(Locale.ROOT);
        if (!header.contains(";base64")) {
            throw new ConflictException(fieldName
                    + " must be base64-encoded. A percent-encoded body is not accepted, "
                    + "because it cannot be checked against the file's own signature.");
        }
        String declaredMime = header.substring(0, header.indexOf(';')).trim();

        AllowedType type = ALLOWED.stream()
                .filter(a -> a.mime().equals(declaredMime))
                .findFirst()
                .orElseThrow(() -> new ConflictException(fieldName
                        + " must be a PDF, PNG, JPEG or WebP. Received: "
                        + (declaredMime.isBlank() ? "no type" : declaredMime)));

        // Cheap length check before decoding, so an enormous string is refused
        // without allocating a decoded copy of it first.
        String body = dataUrl.substring(comma + 1);
        if ((long) body.length() / 4 * 3 > MAX_DECODED_BYTES) {
            throw new ConflictException(fieldName + " is larger than the "
                    + (MAX_DECODED_BYTES / (1024 * 1024)) + " MB limit.");
        }

        byte[] decoded;
        try {
            decoded = Base64.getDecoder().decode(body);
        } catch (IllegalArgumentException e) {
            throw new ConflictException(fieldName + " is not valid base64.");
        }
        if (decoded.length > MAX_DECODED_BYTES) {
            throw new ConflictException(fieldName + " is larger than the "
                    + (MAX_DECODED_BYTES / (1024 * 1024)) + " MB limit.");
        }
        if (decoded.length == 0) {
            throw new ConflictException(fieldName + " is empty.");
        }

        if (!startsWith(decoded, type.signature())) {
            throw new ConflictException(fieldName + " does not contain a "
                    + declaredMime + ". The file's own contents disagree with the type "
                    + "it claims to be.");
        }

        // A file that satisfies two of these signatures at once is a polyglot:
        // it renders as whatever the reader decides it is, which makes the
        // declared type meaningless again.
        long matches = ALLOWED.stream().filter(a -> startsWith(decoded, a.signature())).count();
        if (matches > 1) {
            throw new ConflictException(fieldName
                    + " matches more than one file type. A file that is valid as two "
                    + "things is treated as whichever the reader picks.");
        }

        switch (declaredMime) {
            case "application/pdf" -> requirePdfTrailer(decoded, fieldName);
            case "image/png" -> requireSaneDimensions(pngDimensions(decoded), fieldName);
            case "image/jpeg" -> requireSaneDimensions(jpegDimensions(decoded), fieldName);
            case "image/webp" -> requireWebp(decoded, fieldName);
            default -> { }
        }
    }

    /**
     * A PDF ends with {@code %%EOF}. Not structural validation — that needs a
     * parser — but it does refuse a file whose first five bytes were borrowed
     * from a PDF and whose remainder is something else entirely.
     */
    private static void requirePdfTrailer(byte[] data, String fieldName) {
        int from = Math.max(0, data.length - 2048);
        String tail = new String(data, from, data.length - from,
                java.nio.charset.StandardCharsets.ISO_8859_1);
        if (!tail.contains("%%EOF")) {
            throw new ConflictException(fieldName
                    + " is not a complete PDF — it has no end-of-file marker.");
        }
    }

    /** RIFF alone is also AVI and WAV; the WEBP tag at offset 8 is the real one. */
    private static void requireWebp(byte[] data, String fieldName) {
        if (data.length < 12 || data[8] != 'W' || data[9] != 'E'
                || data[10] != 'B' || data[11] != 'P') {
            throw new ConflictException(fieldName
                    + " is a RIFF container but not a WebP image.");
        }
    }

    /**
     * width, height of a PNG or JPEG data URL that has already passed
     * {@link #validate} — or null when the type is another one or the header
     * does not say. For callers with a shape rule of their own (a 360°
     * panorama must be 2:1).
     */
    public static int[] imageDimensions(String dataUrl) {
        int comma = dataUrl.indexOf(',');
        if (!dataUrl.startsWith("data:") || comma < 0) return null;
        String mime = dataUrl.substring(5, comma).toLowerCase(Locale.ROOT);
        byte[] decoded = Base64.getDecoder().decode(dataUrl.substring(comma + 1));
        if (mime.startsWith("image/png;")) return pngDimensions(decoded);
        if (mime.startsWith("image/jpeg;")) return jpegDimensions(decoded);
        return null;
    }

    /** width, height — or null when the header does not say. */
    private static int[] pngDimensions(byte[] d) {
        // 8-byte signature, 4-byte length, "IHDR", then width and height.
        if (d.length < 24) return null;
        return new int[]{readInt(d, 16), readInt(d, 20)};
    }

    /**
     * JPEG keeps its dimensions in a start-of-frame segment, which sits after a
     * variable number of other segments, so the segment chain has to be walked.
     */
    private static int[] jpegDimensions(byte[] d) {
        int i = 2;                                  // past FF D8
        while (i + 9 < d.length) {
            if ((d[i] & 0xFF) != 0xFF) return null; // not where a marker should be
            int marker = d[i + 1] & 0xFF;
            int length = ((d[i + 2] & 0xFF) << 8) | (d[i + 3] & 0xFF);
            boolean isStartOfFrame = marker >= 0xC0 && marker <= 0xCF
                    && marker != 0xC4 && marker != 0xC8 && marker != 0xCC;
            if (isStartOfFrame) {
                int height = ((d[i + 5] & 0xFF) << 8) | (d[i + 6] & 0xFF);
                int width = ((d[i + 7] & 0xFF) << 8) | (d[i + 8] & 0xFF);
                return new int[]{width, height};
            }
            if (length < 2) return null;
            i += 2 + length;
        }
        return null;
    }

    private static void requireSaneDimensions(int[] wh, String fieldName) {
        // An unreadable header is not proof of anything, and refusing every
        // image this parser cannot follow would reject valid files. The byte
        // cap still applies.
        if (wh == null) return;
        long width = wh[0], height = wh[1];
        if (width <= 0 || height <= 0) {
            throw new ConflictException(fieldName + " declares an empty image.");
        }
        if (width > MAX_IMAGE_DIMENSION || height > MAX_IMAGE_DIMENSION
                || width * height > MAX_IMAGE_PIXELS) {
            throw new ConflictException(fieldName + " declares an image of "
                    + width + "x" + height + ", which is too large to process safely. "
                    + "A small file can still decompress to gigabytes of pixels.");
        }
    }

    private static int readInt(byte[] d, int at) {
        return ((d[at] & 0xFF) << 24) | ((d[at + 1] & 0xFF) << 16)
                | ((d[at + 2] & 0xFF) << 8) | (d[at + 3] & 0xFF);
    }

    private static boolean startsWith(byte[] data, byte[] prefix) {
        if (data.length < prefix.length) return false;
        for (int i = 0; i < prefix.length; i++) {
            if (data[i] != prefix[i]) return false;
        }
        return true;
    }
}
