package com.example.fitlink.file.service;

import com.example.fitlink.auth.model.AuthenticatedUser;
import com.example.fitlink.common.exception.BadRequestException;
import com.example.fitlink.common.exception.ServiceUnavailableException;
import com.example.fitlink.common.validation.StoredDocumentPolicy;
import com.example.fitlink.file.model.FilePurpose;
import com.example.fitlink.file.model.StoredFile;
import com.example.fitlink.file.repository.StoredFileRepository;
import com.example.fitlink.provider.storage.StorageProvider;
import com.example.fitlink.provider.storage.StorageProvider.Visibility;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import java.util.UUID;

/**
 * The one way a file gets into FitLink, and the one way its URL gets out.
 *
 * <h2>In</h2>
 * Screens still send a base64 data URL in the JSON body, as they always have —
 * the API did not change shape. What changed is where it lands:
 * {@link #store} validates it ({@link StoredDocumentPolicy}), checks the type
 * suits the {@link FilePurpose}, strips photo metadata, writes the bytes to R2
 * under a key made from a fresh UUID, and records a {@code files} row.
 *
 * <p>The object is written before the row commits. If the surrounding
 * transaction then rolls back — a validation failure later in the same
 * request, say — the object is deleted again, so a failed request leaves no
 * stray upload behind.
 *
 * <h2>Out</h2>
 * {@link #url} returns a public file's permanent address, or for a private one
 * a signed URL that expires in {@link #PRIVATE_URL_TTL}. It must only be
 * called while building a response the endpoint has already authorised: the
 * signature is the grant. The frontend never sees the secret key. A signed URL
 * does carry the account id, the private bucket's name and the access-key id —
 * that is how S3 signing works, and none of them grants anything alone.
 */
@Service
@RequiredArgsConstructor
public class FileStorageService {

    private static final Logger log = LoggerFactory.getLogger(FileStorageService.class);

    /**
     * Long enough to read a page and open the document on it; short enough
     * that a copied link is dead by the time it could be shared on. A screen
     * opened again fetches a fresh one.
     */
    public static final Duration PRIVATE_URL_TTL = Duration.ofMinutes(15);

    public static final String VALIDATED = "VALIDATED";

    private final StorageProvider storage;
    private final StoredFileRepository repository;

    /**
     * Stores an uploaded data URL.
     *
     * @param dataUrl     {@code data:<type>;base64,...} as the screens send it
     * @param ownerUserId whose file it is; null for platform artwork
     */
    public StoredFile store(String dataUrl, FilePurpose purpose, Long ownerUserId) {
        if (dataUrl == null || dataUrl.isBlank()) {
            throw new BadRequestException(purpose.label() + " is empty.");
        }
        // The declared type is checked against the purpose first, so a PDF sent
        // as a banner is "wrong kind of file" (400) rather than whatever the
        // byte-level checks would have made of it.
        String contentType = declaredType(dataUrl);
        if (contentType != null && !purpose.contentTypes().contains(contentType)) {
            throw new BadRequestException(purpose.label() + " must be "
                    + (purpose.contentTypes().contains("application/pdf")
                        ? (purpose.contentTypes().size() == 1 ? "a PDF." : "a PDF, PNG, JPEG or WebP.")
                        : "a PNG, JPEG or WebP picture."));
        }
        StoredDocumentPolicy.validate(dataUrl, purpose.label());
        int comma = dataUrl.indexOf(',');
        if (!storage.isConfigured()) {
            throw new ServiceUnavailableException(
                    "File uploads are unavailable right now. Please try again later.");
        }

        byte[] bytes = ImageMetadataStripper.strip(contentType,
                Base64.getDecoder().decode(dataUrl.substring(comma + 1)), purpose.label());

        StoredFile file = StoredFile.builder()
                .id(UUID.randomUUID())
                .purpose(purpose)
                .visibility(purpose.visibility())
                .contentType(contentType)
                .sizeBytes(bytes.length)
                .sha256(sha256(bytes))
                .ownerUserId(ownerUserId)
                .uploadedByUserId(currentUserId())
                .processingStatus(VALIDATED)
                .createdAt(LocalDateTime.now())
                .build();

        storage.put(file.storageKey(), contentType, bytes, purpose.visibility());
        removeIfRolledBack(file);
        // Flushed so plain-SQL callers (InlineFileMigrator) can reference the row
        // in the same transaction.
        return repository.saveAndFlush(file);
    }

    /**
     * The value a replaceable picture field (profile photo, gym cover, banner,
     * hero slide) should hold after an edit.
     *
     * <ul>
     *   <li>a data URL — a new upload: stored, and the old file discarded once
     *       this commits;</li>
     *   <li>the field's own current URL — the edit form echoing back what it
     *       loaded: nothing changes;</li>
     *   <li>blank — the picture is removed.</li>
     * </ul>
     *
     * Anything else — a link to a picture somewhere else — is refused. Nothing
     * here fetches outside URLs, so a picture is only ever one uploaded here.
     *
     * @return the file the field should now point at, or null for none
     */
    public StoredFile replace(StoredFile current, String currentInline, String incoming,
                              FilePurpose purpose, Long ownerUserId) {
        if (incoming.isBlank()) {
            discard(current);
            return null;
        }
        if (incoming.startsWith("data:")) {
            StoredFile next = store(incoming, purpose, ownerUserId);
            discard(current);
            return next;
        }
        if (incoming.equals(urlOrInline(current, currentInline))) {
            return current;
        }
        throw new BadRequestException(purpose.label()
                + " must be uploaded as a picture, not given as a link.");
    }

    /** True when {@link #replace} would keep the field as it is. */
    public boolean isUnchanged(StoredFile current, String currentInline, String incoming) {
        return incoming != null && !incoming.isBlank() && !incoming.startsWith("data:")
                && incoming.equals(urlOrInline(current, currentInline));
    }

    /**
     * The file's URL. Call only for a response the caller is allowed to see —
     * for a private file, the signature issued here is the access grant.
     */
    public String url(StoredFile file) {
        // Bytes removed (a rejected certificate after 30 days): no URL, so the
        // screens say "not available" instead of loading a dead link.
        if (file == null || file.getBytesRemovedAt() != null) return null;
        return file.getVisibility() == Visibility.PUBLIC
                ? storage.publicUrl(file.storageKey())
                : storage.signedUrl(file.storageKey(), PRIVATE_URL_TTL);
    }

    /** The file's URL, or the pre-R2 inline value for a row not yet migrated. */
    public String urlOrInline(StoredFile file, String inline) {
        return file != null ? url(file) : inline;
    }

    /** The public URL for a public file known only by id and type — for native
     *  queries that select the columns rather than the entity. */
    public String publicUrl(UUID id, String contentType) {
        if (id == null) return null;
        StoredFile probe = StoredFile.builder().id(id).contentType(contentType).build();
        return storage.publicUrl(probe.storageKey());
    }

    /** Whether a file's content type is an image — the screens show images
     *  inline and PDFs in a viewer, and a signed URL no longer says which. */
    public static String contentTypeOf(StoredFile file, String inline) {
        if (file != null) return file.getContentType();
        if (inline == null) return null;
        if (inline.startsWith("data:")) {
            int semi = inline.indexOf(';');
            return semi > 5 ? inline.substring(5, semi) : null;
        }
        return "application/pdf";                           // legacy raw base64 health PDFs
    }

    /**
     * The file is no longer attached to anything. The row is marked deleted
     * now; the object is removed once the transaction commits — unless the
     * purpose keeps its bytes as a record ({@link FilePurpose#keepsBytes}).
     */
    public void discard(StoredFile file) {
        if (file == null || file.getDeletedAt() != null) return;
        LocalDateTime now = LocalDateTime.now();
        file.setDeletedAt(now);
        if (!file.getPurpose().keepsBytes()) {
            file.setBytesRemovedAt(now);
            afterCommit(() -> deleteQuietly(file));
        }
        repository.save(file);
    }

    private void removeIfRolledBack(StoredFile file) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) return;
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != STATUS_COMMITTED) deleteQuietly(file);
            }
        });
    }

    private void afterCommit(Runnable action) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            action.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                action.run();
            }
        });
    }

    /** A failed removal leaves an unreferenced object, never a broken row, so
     *  it is logged rather than surfaced to someone who only saved a form. */
    private void deleteQuietly(StoredFile file) {
        try {
            storage.delete(file.storageKey(), file.getVisibility());
        } catch (RuntimeException e) {
            log.warn("Could not remove object {} from storage; it is now unreferenced",
                    file.storageKey(), e);
        }
    }

    /** The MIME type a data URL claims, or null when it does not parse as one
     *  (StoredDocumentPolicy then says what is wrong with it). */
    private static String declaredType(String dataUrl) {
        int semi = dataUrl.indexOf(';');
        int comma = dataUrl.indexOf(',');
        if (!dataUrl.startsWith("data:") || semi < 5 || (comma >= 0 && semi > comma)) return null;
        return dataUrl.substring(5, semi).trim().toLowerCase(Locale.ROOT);
    }

    private static Long currentUserId() {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null && authentication.getPrincipal() instanceof AuthenticatedUser me
                ? me.userId()
                : null;
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
