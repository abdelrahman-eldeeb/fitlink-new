package com.example.fitlink.file.service;

import com.example.fitlink.file.model.FilePurpose;
import com.example.fitlink.file.model.StoredFile;
import com.example.fitlink.provider.storage.StorageProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Map;

/**
 * Copies files still stored inline (pre-R2 base64 in a TEXT column) into R2.
 *
 * <p>Runs once the application is up, and is idempotent by construction: it
 * only picks rows whose {@code *_file_id} is still null, and sets it as it
 * goes, so the second run finds nothing. Each row is its own transaction — a
 * file that fails (an old upload that no longer passes validation, a network
 * blip) is logged and left inline, readable exactly as before, and retried at
 * the next start.
 *
 * <p>The inline value is deliberately left in place: it is the rollback path
 * until the owner has checked the copies, and a later phase clears it.
 *
 * <p>Off in the integration tests ({@code fitlink.storage.migrate-inline-files});
 * {@code InlineFileMigrationIT} calls {@link #migrateAll()} directly.
 */
@Component
public class InlineFileMigrator {

    private static final Logger log = LoggerFactory.getLogger(InlineFileMigrator.class);

    /** One inline column: which rows, whose file, and where the id goes. */
    record Slot(String table, String keyColumn, String inlineColumn, String fileColumn,
                FilePurpose purpose, String ownerSql) {

        String selectSql() {
            return "SELECT t." + keyColumn + " AS row_key, t." + inlineColumn + " AS inline, "
                    + ownerSql + " AS owner FROM " + table + " t"
                    + " WHERE t." + fileColumn + " IS NULL AND t." + inlineColumn + " IS NOT NULL"
                    + " AND t." + inlineColumn + " <> ''";
        }

        String updateSql() {
            return "UPDATE " + table + " SET " + fileColumn + " = ? WHERE " + keyColumn
                    + " = ? AND " + fileColumn + " IS NULL";
        }
    }

    static final List<Slot> SLOTS = List.of(
            new Slot("coach_certifications", "id", "pdf_data", "document_file_id", FilePurpose.COACH_CERTIFICATE,
                    "(SELECT cp.user_id FROM coach_profiles cp WHERE cp.id = t.coach_profile_id)"),
            new Slot("health_notes", "id", "pdf_attachment", "pdf_file_id", FilePurpose.HEALTH_NOTE_PDF,
                    "(SELECT cl.user_id FROM client_profiles cl WHERE cl.id = t.client_profile_id)"),
            new Slot("coach_portfolio_photos", "id", "image_data", "image_file_id", FilePurpose.PORTFOLIO_PHOTO,
                    "(SELECT cp.user_id FROM coach_profiles cp WHERE cp.id = t.coach_profile_id)"),
            new Slot("penalty_appeals", "id", "evidence", "evidence_file_id", FilePurpose.PENALTY_EVIDENCE,
                    "t.submitted_by_user_id"),
            new Slot("coach_profiles", "id", "photo_image", "photo_file_id", FilePurpose.COACH_PHOTO,
                    "t.user_id"),
            new Slot("gyms", "id", "cover_image", "cover_file_id", FilePurpose.GYM_COVER,
                    "t.manager_user_id"),
            new Slot("gym_areas", "id", "panorama_image", "panorama_file_id", FilePurpose.GYM_PANORAMA,
                    "(SELECT g.manager_user_id FROM gyms g WHERE g.id = t.gym_id)"),
            new Slot("hero_slides", "slot", "image", "image_file_id", FilePurpose.HERO_SLIDE,
                    "CAST(NULL AS BIGINT)"),
            new Slot("banners", "id", "image", "image_file_id", FilePurpose.BANNER,
                    "CAST(NULL AS BIGINT)"));

    private final JdbcTemplate jdbc;
    private final FileStorageService files;
    private final StorageProvider storage;
    private final TransactionTemplate perRow;
    private final boolean enabled;

    public InlineFileMigrator(JdbcTemplate jdbc, FileStorageService files, StorageProvider storage,
                              PlatformTransactionManager transactionManager,
                              @Value("${fitlink.storage.migrate-inline-files:true}") boolean enabled) {
        this.jdbc = jdbc;
        this.files = files;
        this.storage = storage;
        this.perRow = new TransactionTemplate(transactionManager);
        this.enabled = enabled;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onStartup() {
        if (!enabled) return;
        if (!storage.isConfigured()) {
            log.warn("File storage is not configured; inline files stay in the database.");
            return;
        }
        migrateAll();
    }

    /** @return how many files were copied to storage */
    public int migrateAll() {
        int copied = 0;
        int failed = 0;
        for (Slot slot : SLOTS) {
            for (Map<String, Object> row : jdbc.queryForList(slot.selectSql())) {
                if (migrate(slot, row)) copied++;
                else failed++;
            }
        }
        if (copied > 0 || failed > 0) {
            log.info("Inline files copied to storage: {} copied, {} left inline after a failure",
                    copied, failed);
        }
        return copied;
    }

    private boolean migrate(Slot slot, Map<String, Object> row) {
        Object key = row.get("row_key");
        try {
            perRow.executeWithoutResult(status -> {
                StoredFile file = files.store(asDataUrl((String) row.get("inline")), slot.purpose(),
                        row.get("owner") == null ? null : ((Number) row.get("owner")).longValue());
                jdbc.update(slot.updateSql(), file.getId(), key);
            });
            return true;
        } catch (RuntimeException e) {
            log.warn("Could not copy {}.{} for row {} to storage; it stays inline: {}",
                    slot.table(), slot.inlineColumn(), key, e.getMessage());
            return false;
        }
    }

    /** Old health-note PDFs were stored as bare base64. */
    private static String asDataUrl(String inline) {
        return inline.startsWith("data:") ? inline : "data:application/pdf;base64," + inline;
    }
}
