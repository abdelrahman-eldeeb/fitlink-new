package com.example.fitlink.file.model;

import com.example.fitlink.provider.storage.StorageProvider.Visibility;

import java.util.Set;

/**
 * What an uploaded file is for — and therefore who may see it.
 *
 * <p>Visibility is a property of the purpose, never of the request
 * (FILE_SECURITY §4): the caller says "this is a certificate", and a certificate
 * is private. The database repeats the mapping in {@code chk_files_visibility},
 * so a slip on one side cannot publish a private document.
 *
 * <p>Private files are reachable only through a short-lived signed URL, issued
 * inside a response the endpoint has already authorised. Portfolio photos are
 * private although the coach's profile shows them: they are other people's
 * bodies, shared on consent, and a permanent public URL would outlive a
 * withdrawn consent in every place it was copied to.
 */
public enum FilePurpose {

    COACH_CERTIFICATE(Visibility.PRIVATE, true, "Certification", Types.DOCUMENT),
    HEALTH_NOTE_PDF(Visibility.PRIVATE, false, "Health note PDF", Types.PDF),
    PORTFOLIO_PHOTO(Visibility.PRIVATE, false, "Portfolio photo", Types.IMAGE),
    PENALTY_EVIDENCE(Visibility.PRIVATE, true, "Evidence", Types.DOCUMENT),
    COACH_PHOTO(Visibility.PUBLIC, false, "Profile photo", Types.IMAGE),
    GYM_COVER(Visibility.PUBLIC, false, "Cover image", Types.IMAGE),
    GYM_PANORAMA(Visibility.PUBLIC, false, "Panorama image", Types.IMAGE),
    HERO_SLIDE(Visibility.PUBLIC, false, "Slide image", Types.IMAGE),
    BANNER(Visibility.PUBLIC, false, "The banner image", Types.IMAGE);

    private final Visibility visibility;
    private final boolean keepsBytes;
    private final String label;
    private final Set<String> contentTypes;

    FilePurpose(Visibility visibility, boolean keepsBytes, String label, Set<String> contentTypes) {
        this.visibility = visibility;
        this.keepsBytes = keepsBytes;
        this.label = label;
        this.contentTypes = contentTypes;
    }

    public Visibility visibility() { return visibility; }

    /**
     * Whether the object survives its row being deleted. True for documents a
     * decision was made on — a certificate an approval rested on, evidence an
     * appeal was judged by — so the record keeps what it was decided from.
     */
    public boolean keepsBytes() { return keepsBytes; }

    /** How validation messages name the field. */
    public String label() { return label; }

    public Set<String> contentTypes() { return contentTypes; }

    private static final class Types {
        static final Set<String> IMAGE = Set.of("image/png", "image/jpeg", "image/webp");
        static final Set<String> PDF = Set.of("application/pdf");
        static final Set<String> DOCUMENT =
                Set.of("application/pdf", "image/png", "image/jpeg", "image/webp");
    }
}
