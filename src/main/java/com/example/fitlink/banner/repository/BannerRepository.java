package com.example.fitlink.banner.repository;

import com.example.fitlink.banner.dto.BannerDtos.TargetOption;
import com.example.fitlink.banner.model.Banner;
import com.example.fitlink.banner.model.BannerAudience;
import com.example.fitlink.banner.model.BannerLanguage;
import com.example.fitlink.schedule.model.ClassSchedule;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

public interface BannerRepository extends JpaRepository<Banner, Long> {

    List<Banner> findByAudienceOrderByDisplayOrderAscIdAsc(BannerAudience audience);

    List<Banner> findByAudienceAndLanguageOrderByDisplayOrderAscIdAsc(BannerAudience audience,
                                                                      BannerLanguage language);

    List<Banner> findAllByOrderByAudienceAscDisplayOrderAscIdAsc();

    /**
     * What a home page may show right now: active, inside its window, in the
     * admin's order. Whether the record it points at is still open is checked
     * afterwards, in one query per kind (BannerService.liveTargets).
     */
    @Query("""
            SELECT b FROM Banner b
            WHERE b.audience = :audience
              AND b.language = :language
              AND b.status = com.example.fitlink.banner.model.BannerStatus.ACTIVE
              AND (b.startsAt IS NULL OR b.startsAt <= :now)
              AND (b.endsAt IS NULL OR b.endsAt >= :now)
            ORDER BY b.displayOrder ASC, b.id ASC
            """)
    List<Banner> findVisible(@Param("audience") BannerAudience audience,
                             @Param("language") BannerLanguage language,
                             @Param("now") LocalDateTime now);

    @Query("SELECT COALESCE(MAX(b.displayOrder), 0) FROM Banner b "
            + "WHERE b.audience = :audience AND b.language = :language")
    int maxDisplayOrder(@Param("audience") BannerAudience audience, @Param("language") BannerLanguage language);

    // ── the records a banner may point at ─────────────────────────────────
    // "Open" means what a client can actually reach: an approved coach or gym
    // whose account is not suspended (the same rule as the client coach
    // search), and a class that is still on, not yet past, at such a gym.

    @Query("""
            SELECT new com.example.fitlink.banner.dto.BannerDtos$TargetOption(c.id, u.fullName, c.city)
            FROM CoachProfile c JOIN c.user u
            WHERE c.id IN :ids AND c.approvalStatus = 'APPROVED' AND u.status <> 'SUSPENDED'
            """)
    List<TargetOption> openCoaches(@Param("ids") Collection<Long> ids);

    @Query("""
            SELECT new com.example.fitlink.banner.dto.BannerDtos$TargetOption(g.id, g.businessName, g.city)
            FROM Gym g JOIN g.manager m
            WHERE g.id IN :ids AND g.approvalStatus = 'APPROVED' AND m.status <> 'SUSPENDED'
            """)
    List<TargetOption> openGyms(@Param("ids") Collection<Long> ids);

    @Query("""
            SELECT cs FROM ClassSchedule cs JOIN FETCH cs.gym g JOIN g.manager m
            WHERE cs.id IN :ids AND cs.isActive = true AND cs.cancelledNoCoachAt IS NULL
              AND cs.classDate >= :today
              AND g.approvalStatus = 'APPROVED' AND m.status <> 'SUSPENDED'
            """)
    List<ClassSchedule> openClasses(@Param("ids") Collection<Long> ids, @Param("today") LocalDate today);

    // ── the admin form's pickers ──────────────────────────────────────────

    @Query("""
            SELECT new com.example.fitlink.banner.dto.BannerDtos$TargetOption(c.id, u.fullName, c.city)
            FROM CoachProfile c JOIN c.user u
            WHERE c.approvalStatus = 'APPROVED' AND u.status <> 'SUSPENDED'
              AND LOWER(u.fullName) LIKE :pattern
            ORDER BY u.fullName
            """)
    List<TargetOption> searchCoaches(@Param("pattern") String pattern, Pageable page);

    @Query("""
            SELECT new com.example.fitlink.banner.dto.BannerDtos$TargetOption(g.id, g.businessName, g.city)
            FROM Gym g JOIN g.manager m
            WHERE g.approvalStatus = 'APPROVED' AND m.status <> 'SUSPENDED'
              AND LOWER(g.businessName) LIKE :pattern
            ORDER BY g.businessName
            """)
    List<TargetOption> searchGyms(@Param("pattern") String pattern, Pageable page);

    @Query("""
            SELECT cs FROM ClassSchedule cs JOIN FETCH cs.gym g JOIN g.manager m
            WHERE cs.isActive = true AND cs.cancelledNoCoachAt IS NULL AND cs.classDate >= :today
              AND g.approvalStatus = 'APPROVED' AND m.status <> 'SUSPENDED'
              AND (LOWER(cs.className) LIKE :pattern OR LOWER(g.businessName) LIKE :pattern)
            ORDER BY cs.classDate, cs.startTime
            """)
    List<ClassSchedule> searchClasses(@Param("pattern") String pattern, @Param("today") LocalDate today,
                                      Pageable page);
}
