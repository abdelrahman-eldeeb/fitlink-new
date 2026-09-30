package com.example.fitlink.file.service;

import com.example.fitlink.common.scheduling.SchedulerLock;
import com.example.fitlink.provider.storage.StorageProvider;
import com.example.fitlink.provider.storage.StorageProvider.Visibility;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Deletes certificate documents 30 days after a rejection (owner decision
 * 2026-09-30, phase_ca).
 *
 * <p>A certificate's file is normally kept for good — an approval rests on it.
 * A rejected one supports nothing, and coach sign-up is anonymous, so without
 * this every rejected sign-up would be stored forever. Either rejection counts:
 * the certificate's own, or the coach account's (all its certificates). Pending
 * sign-ups are never touched. A file uploaded within the last 30 days is not
 * touched either, so a rejected coach who sends a new document gets their own
 * 30 days for it.
 *
 * <p>Only the document goes. The certificate row, its status and reason, and
 * the {@code files} row stay — with {@code bytes_removed_at} set — so the record
 * of what was decided survives; the screens then show "not available".
 *
 * <p>Per file: the object is deleted first, then the rows are updated. If the
 * update fails, the next run finds the file again and a second delete of a
 * missing object is harmless — the order heals itself; the other one would
 * leave rows claiming bytes that still exist.
 */
@Component
@RequiredArgsConstructor
public class RejectedCertificateSweeper {

    private static final Logger log = LoggerFactory.getLogger(RejectedCertificateSweeper.class);

    static final int RETENTION_DAYS = 30;

    private final JdbcTemplate jdbc;
    private final StorageProvider storage;
    private final TransactionTemplate transactions;
    private final SchedulerLock schedulerLock;

    /** Daily at 03:30 — nothing here is urgent, and nobody is reviewing then. */
    @Scheduled(cron = "0 30 3 * * *")
    public void sweep() {
        schedulerLock.runExclusively("rejected-certificate-purge", () -> purge(LocalDateTime.now()));
    }

    /** @return how many documents were deleted */
    public int purge(LocalDateTime now) {
        if (!storage.isConfigured()) return 0;
        LocalDateTime cutoff = now.minusDays(RETENTION_DAYS);
        List<Map<String, Object>> due = jdbc.queryForList("""
                SELECT c.id AS cert_id, f.id AS file_id, f.content_type
                  FROM coach_certifications c
                  JOIN coach_profiles p ON p.id = c.coach_profile_id
                  JOIN files f ON f.id = c.document_file_id
                 WHERE f.bytes_removed_at IS NULL
                   AND f.created_at < ?
                   AND ((c.status = 'REJECTED' AND c.rejected_at < ?)
                     OR (p.approval_status = 'REJECTED' AND p.rejected_at < ?))
                """, cutoff, cutoff, cutoff);

        int removed = 0;
        for (Map<String, Object> row : due) {
            UUID fileId = (UUID) row.get("file_id");
            String key = fileId + "." + switch ((String) row.get("content_type")) {
                case "application/pdf" -> "pdf";
                case "image/png" -> "png";
                case "image/jpeg" -> "jpg";
                default -> "webp";
            };
            try {
                storage.delete(key, Visibility.PRIVATE);
                transactions.executeWithoutResult(status -> {
                    jdbc.update("UPDATE files SET deleted_at = COALESCE(deleted_at, ?), bytes_removed_at = ? "
                            + "WHERE id = ?", now, now, fileId);
                    // The pre-R2 inline copy is the same document; it goes too.
                    jdbc.update("UPDATE coach_certifications SET pdf_data = NULL WHERE id = ?", row.get("cert_id"));
                });
                removed++;
            } catch (RuntimeException e) {
                log.warn("Could not delete rejected certificate {}; will retry: {}", key, e.getMessage());
            }
        }
        if (removed > 0) {
            log.info("Deleted {} certificate document(s) rejected more than {} days ago", removed, RETENTION_DAYS);
        }
        return removed;
    }
}
