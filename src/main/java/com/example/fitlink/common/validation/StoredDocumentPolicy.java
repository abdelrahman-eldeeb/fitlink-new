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
 * Not virus scanning, not PDF structure parsing, not a decompression-bomb
 * defence. A well-formed PDF that exploits a reader is accepted here, and so is
 * an image that decompresses to something enormous. Those need a real pipeline
 * with object storage and an out-of-band scanner — see FILE_SECURITY.md. This
 * closes the unbounded write and the type confusion, which are the two things
 * reachable from an anonymous request today.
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

    /** What a certificate may legitimately be. */
    private record AllowedType(String mime, List<byte[]> signatures) {}

    private static final List<AllowedType> ALLOWED = List.of(
            new AllowedType("application/pdf", List.of(
                    new byte[]{'%', 'P', 'D', 'F', '-'})),
            new AllowedType("image/png", List.of(
                    new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A})),
            new AllowedType("image/jpeg", List.of(
                    new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF})),
            new AllowedType("image/webp", List.of(
                    new byte[]{'R', 'I', 'F', 'F'})));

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

        if (type.signatures().stream().noneMatch(sig -> startsWith(decoded, sig))) {
            throw new ConflictException(fieldName + " does not contain a "
                    + declaredMime + ". The file's own contents disagree with the type "
                    + "it claims to be.");
        }
    }

    private static boolean startsWith(byte[] data, byte[] prefix) {
        if (data.length < prefix.length) return false;
        for (int i = 0; i < prefix.length; i++) {
            if (data[i] != prefix[i]) return false;
        }
        return true;
    }
}
