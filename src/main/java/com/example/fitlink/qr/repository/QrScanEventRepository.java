package com.example.fitlink.qr.repository;

import com.example.fitlink.qr.model.QrScanEvent;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface QrScanEventRepository extends JpaRepository<QrScanEvent, Long> {

    @Query("""
            SELECT e FROM QrScanEvent e WHERE e.credential.id = :credentialId
            ORDER BY e.scannedAt DESC
            """)
    List<QrScanEvent> findByCredentialId(@Param("credentialId") Long credentialId);

    /** The security-alerts feed. */
    @Query("SELECT e FROM QrScanEvent e WHERE e.suspicious = true ORDER BY e.scannedAt DESC")
    List<QrScanEvent> findSuspicious(Pageable pageable);

    /** Failed attempts from one address in a window — a run of these is
     *  somebody working through guesses rather than one mis-scan. */
    @Query("""
            SELECT COUNT(e) FROM QrScanEvent e
            WHERE e.clientIp = :ip AND e.outcome <> 'VALID' AND e.scannedAt > :since
            """)
    long countRecentFailuresFromIp(@Param("ip") String ip, @Param("since") LocalDateTime since);

    /** How many distinct addresses have presented this one credential lately.
     *  One code arriving from several networks within minutes is the closest
     *  honest proxy this system has for "in two places at once". */
    @Query("""
            SELECT COUNT(DISTINCT e.clientIp) FROM QrScanEvent e
            WHERE e.credential.id = :credentialId AND e.scannedAt > :since
            """)
    long countDistinctIpsForCredential(@Param("credentialId") Long credentialId,
                                       @Param("since") LocalDateTime since);

    @Query("SELECT COUNT(e) FROM QrScanEvent e WHERE e.suspicious = true AND e.scannedAt > :since")
    long countSuspiciousSince(@Param("since") LocalDateTime since);

    @Query("SELECT COUNT(e) FROM QrScanEvent e WHERE e.scannedAt > :since")
    long countSince(@Param("since") LocalDateTime since);
}
