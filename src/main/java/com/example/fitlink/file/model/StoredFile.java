package com.example.fitlink.file.model;

import com.example.fitlink.provider.storage.StorageProvider.Visibility;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * One object in R2, and what it is (FILE_SECURITY §4).
 *
 * <p>The object's key is derived from the id and the verified type, so the key
 * never contains anything a user typed. Rows are never hard-deleted: a
 * resource that drops its file sets {@link #deletedAt}, and
 * {@link #bytesRemovedAt} records whether the object itself was removed too.
 */
@Entity
@Table(name = "files")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class StoredFile {

    @Id
    private UUID id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private FilePurpose purpose;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Visibility visibility;

    @Column(name = "content_type", nullable = false, length = 100)
    private String contentType;

    @Column(name = "size_bytes", nullable = false)
    private long sizeBytes;

    @Column(nullable = false, length = 64)
    private String sha256;

    /** Whose file it is. Null for platform artwork (hero slides, banners). */
    @Column(name = "owner_user_id")
    private Long ownerUserId;

    /** Who sent it. Differs from the owner when an admin uploads for someone,
     *  and is null at sign-up, before any account is signed in. */
    @Column(name = "uploaded_by_user_id")
    private Long uploadedByUserId;

    @Column(name = "processing_status", nullable = false, length = 20)
    private String processingStatus;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "deleted_at")
    private LocalDateTime deletedAt;

    @Column(name = "bytes_removed_at")
    private LocalDateTime bytesRemovedAt;

    /** The R2 object key: {@code <uuid>.<ext>}. */
    public String storageKey() {
        return id + "." + extension(contentType);
    }

    static String extension(String contentType) {
        return switch (contentType) {
            case "application/pdf" -> "pdf";
            case "image/png" -> "png";
            case "image/jpeg" -> "jpg";
            case "image/webp" -> "webp";
            default -> throw new IllegalStateException("No extension for " + contentType);
        };
    }
}
