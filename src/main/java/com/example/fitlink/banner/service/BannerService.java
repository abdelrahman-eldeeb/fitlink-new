package com.example.fitlink.banner.service;

import com.example.fitlink.banner.dto.BannerDtos.AdminBannerResponse;
import com.example.fitlink.banner.dto.BannerDtos.BannerResponse;
import com.example.fitlink.banner.dto.BannerDtos.ReorderBannersRequest;
import com.example.fitlink.banner.dto.BannerDtos.SaveBannerRequest;
import com.example.fitlink.banner.dto.BannerDtos.TargetOption;
import com.example.fitlink.banner.model.Banner;
import com.example.fitlink.banner.model.BannerAudience;
import com.example.fitlink.banner.model.BannerDestination;
import com.example.fitlink.banner.model.BannerLanguage;
import com.example.fitlink.banner.model.BannerStatus;
import com.example.fitlink.banner.repository.BannerRepository;
import com.example.fitlink.common.exception.BadRequestException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.schedule.model.ClassSchedule;
import com.example.fitlink.file.model.FilePurpose;
import com.example.fitlink.file.service.FileStorageService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Home-page banners (phase_bw): the admin's CRUD and each role's read.
 *
 * <p>The server decides what is shown. A banner reaches a home page only when
 * it is ACTIVE, inside its optional window, and — when it opens a coach, gym or
 * class — that record is still open to clients. A client-side date check would
 * be a second opinion at best; the device clock is not the platform's.
 *
 * <p>Delete is a real DELETE: the row goes, and with it the image, which lives
 * in the row (see {@link Banner}). INACTIVE is the reversible option.
 */
@Service
@RequiredArgsConstructor
public class BannerService {

    private final BannerRepository bannerRepository;
    private final FileStorageService files;

    // ── the home pages ────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<BannerResponse> visibleFor(BannerAudience audience, BannerLanguage language) {
        List<Banner> banners = bannerRepository.findVisible(audience, language, LocalDateTime.now());
        Targets targets = resolve(banners);
        return banners.stream()
                .filter(targets::isOpen)
                .map(b -> new BannerResponse(
                        b.getId(), b.getAudience().name(), b.getLanguage().name(), b.getTitle(), b.getDescription(),
                        files.urlOrInline(b.getImageFile(), b.getImage()),
                        b.getCtaText(), b.getDestinationType().name(), b.getDestinationId(),
                        targets.gymIdOf(b), b.getDisplayOrder()))
                .toList();
    }

    // ── admin ─────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<AdminBannerResponse> listForAdmin(String audienceName, String languageName) {
        List<Banner> banners;
        if (audienceName == null || audienceName.isBlank()) {
            banners = bannerRepository.findAllByOrderByAudienceAscDisplayOrderAscIdAsc();
        } else if (languageName == null || languageName.isBlank()) {
            banners = bannerRepository.findByAudienceOrderByDisplayOrderAscIdAsc(parseAudience(audienceName));
        } else {
            banners = bannerRepository.findByAudienceAndLanguageOrderByDisplayOrderAscIdAsc(
                    parseAudience(audienceName), parseLanguage(languageName));
        }
        Targets targets = resolve(banners);
        LocalDateTime now = LocalDateTime.now();
        return banners.stream().map(b -> toAdmin(b, targets, now)).toList();
    }

    @Transactional
    public AdminBannerResponse create(SaveBannerRequest request) {
        if (request.image() == null || request.image().isBlank()) {
            throw new BadRequestException("Upload a banner image.");
        }
        Banner banner = new Banner();
        apply(banner, request);
        banner.setDisplayOrder(bannerRepository.maxDisplayOrder(banner.getAudience(), banner.getLanguage()) + 1);
        return single(bannerRepository.save(banner));
    }

    @Transactional
    public AdminBannerResponse update(Long id, SaveBannerRequest request) {
        Banner banner = find(id);
        BannerAudience audienceBefore = banner.getAudience();
        BannerLanguage languageBefore = banner.getLanguage();
        apply(banner, request);
        // Moved to another home page or language: it joins the end of that
        // list's order, rather than keeping a number that means something in
        // the old one.
        if (banner.getAudience() != audienceBefore || banner.getLanguage() != languageBefore) {
            banner.setDisplayOrder(bannerRepository.maxDisplayOrder(banner.getAudience(), banner.getLanguage()) + 1);
        }
        return single(bannerRepository.save(banner));
    }

    @Transactional
    public AdminBannerResponse setStatus(Long id, String status) {
        Banner banner = find(id);
        banner.setStatus(parseStatus(status));
        return single(bannerRepository.save(banner));
    }

    /**
     * Rewrites one audience's order in one language. The list must be exactly
     * those banners — all of them, once each — so a stale screen (a banner added or
     * deleted since it loaded) is refused instead of half-applied.
     */
    @Transactional
    public List<AdminBannerResponse> reorder(ReorderBannersRequest request) {
        BannerAudience audience = parseAudience(request.audience());
        BannerLanguage language = parseLanguage(request.language());
        List<Banner> current = bannerRepository.findByAudienceAndLanguageOrderByDisplayOrderAscIdAsc(audience, language);
        Set<Long> currentIds = current.stream().map(Banner::getId).collect(Collectors.toSet());
        List<Long> order = request.bannerIds();
        if (order.size() != currentIds.size() || !new HashSet<>(order).equals(currentIds)) {
            throw new BadRequestException(
                    "The banner list has changed since it was loaded. Reload and reorder again.");
        }
        Map<Long, Banner> byId = current.stream().collect(Collectors.toMap(Banner::getId, Function.identity()));
        for (int i = 0; i < order.size(); i++) {
            byId.get(order.get(i)).setDisplayOrder(i + 1);
        }
        bannerRepository.saveAll(current);
        return listForAdmin(audience.name(), language.name());
    }

    /** Permanent: the row goes, and its picture is removed from storage. */
    @Transactional
    public void delete(Long id) {
        Banner banner = find(id);
        files.discard(banner.getImageFile());
        bannerRepository.delete(banner);
    }

    /** The picker behind a destination that opens one record. */
    @Transactional(readOnly = true)
    public List<TargetOption> searchTargets(String destinationName, String query) {
        BannerDestination destination = parseDestination(destinationName);
        String pattern = "%" + (query == null ? "" : query.trim().toLowerCase(Locale.ROOT)) + "%";
        PageRequest firstTwenty = PageRequest.of(0, 20);
        return switch (destination.target()) {
            case COACH -> bannerRepository.searchCoaches(pattern, firstTwenty);
            case GYM -> bannerRepository.searchGyms(pattern, firstTwenty);
            case CLASS -> bannerRepository.searchClasses(pattern, LocalDate.now(), firstTwenty)
                    .stream().map(BannerService::classOption).toList();
            case NONE -> throw new BadRequestException("That destination does not open a single record.");
        };
    }

    // ── validation ────────────────────────────────────────────────────────

    private void apply(Banner banner, SaveBannerRequest r) {
        BannerAudience audience = parseAudience(r.audience());
        BannerDestination destination = parseDestination(r.destinationType());
        if (!destination.allowedFor(audience)) {
            throw new BadRequestException("That destination is not a screen "
                    + audience.name().toLowerCase(Locale.ROOT) + " accounts can open.");
        }

        String cta = blankToNull(r.ctaText());
        if (destination == BannerDestination.NONE) {
            cta = null; // no destination, no button
        } else if (cta == null) {
            throw new BadRequestException("Enter the button text.");
        }

        Long targetId = null;
        if (destination.needsTarget()) {
            if (r.destinationId() == null) {
                throw new BadRequestException("Choose which " + targetNoun(destination) + " the button opens.");
            }
            if (!isOpen(destination.target(), r.destinationId())) {
                throw new BadRequestException("That " + targetNoun(destination)
                        + " does not exist or is not open to clients.");
            }
            targetId = r.destinationId();
        }

        if (r.startsAt() != null && r.endsAt() != null && r.endsAt().isBefore(r.startsAt())) {
            throw new BadRequestException("The end date cannot be before the start date.");
        }

        // An edit that keeps the picture sends back the URL it loaded; only a
        // new data URL is an upload. The old picture's object goes once the
        // edit commits.
        if (r.image() != null && !r.image().isBlank()
                && !files.isUnchanged(banner.getImageFile(), banner.getImage(), r.image())) {
            banner.setImageFile(files.replace(banner.getImageFile(), banner.getImage(),
                    r.image(), FilePurpose.BANNER, null));
            banner.setImage(null);
        }

        String title = r.title().trim();
        if (title.isEmpty()) throw new BadRequestException("Enter a title.");

        banner.setAudience(audience);
        banner.setLanguage(parseLanguage(r.language()));
        banner.setTitle(title);
        banner.setDescription(blankToNull(r.description()));
        banner.setCtaText(cta);
        banner.setDestinationType(destination);
        banner.setDestinationId(targetId);
        banner.setStatus(parseStatus(r.status()));
        banner.setStartsAt(r.startsAt());
        banner.setEndsAt(r.endsAt());
    }

    private boolean isOpen(BannerDestination.Target target, Long id) {
        List<Long> ids = List.of(id);
        return switch (target) {
            case COACH -> !bannerRepository.openCoaches(ids).isEmpty();
            case GYM -> !bannerRepository.openGyms(ids).isEmpty();
            case CLASS -> !bannerRepository.openClasses(ids, LocalDate.now()).isEmpty();
            case NONE -> true;
        };
    }

    private static String targetNoun(BannerDestination d) {
        return d.target().name().toLowerCase(Locale.ROOT);
    }

    private static BannerAudience parseAudience(String name) {
        try {
            return BannerAudience.valueOf(name == null ? "" : name.trim());
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("Choose CLIENT, COACH or GYM.");
        }
    }

    private static BannerLanguage parseLanguage(String name) {
        try {
            return BannerLanguage.valueOf(name == null ? "" : name.trim());
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("Choose EN or AR.");
        }
    }

    private static BannerStatus parseStatus(String name) {
        try {
            return BannerStatus.valueOf(name == null ? "" : name.trim());
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("Choose ACTIVE or INACTIVE.");
        }
    }

    private static BannerDestination parseDestination(String name) {
        try {
            return BannerDestination.valueOf(name == null ? "" : name.trim());
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("That is not a destination a banner can open.");
        }
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private Banner find(Long id) {
        return bannerRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Banner not found."));
    }

    // ── the records banners point at, resolved in one query per kind ──────

    /** Which targets of a batch of banners are open, with their labels and,
     *  for classes, their gym. */
    private record Targets(Map<Long, TargetOption> coaches, Map<Long, TargetOption> gyms,
                           Map<Long, ClassSchedule> classes) {
        boolean isOpen(Banner b) {
            return switch (b.getDestinationType().target()) {
                case COACH -> coaches.containsKey(b.getDestinationId());
                case GYM -> gyms.containsKey(b.getDestinationId());
                case CLASS -> classes.containsKey(b.getDestinationId());
                case NONE -> true;
            };
        }

        Long gymIdOf(Banner b) {
            if (b.getDestinationType().target() != BannerDestination.Target.CLASS) return null;
            ClassSchedule cs = classes.get(b.getDestinationId());
            return cs == null ? null : cs.getGym().getId();
        }

        String labelOf(Banner b) {
            Long id = b.getDestinationId();
            return switch (b.getDestinationType().target()) {
                case COACH -> coaches.containsKey(id) ? coaches.get(id).label() : "Coach #" + id;
                case GYM -> gyms.containsKey(id) ? gyms.get(id).label() : "Gym #" + id;
                case CLASS -> classes.containsKey(id) ? classOption(classes.get(id)).label() : "Class #" + id;
                case NONE -> null;
            };
        }
    }

    private Targets resolve(List<Banner> banners) {
        Map<BannerDestination.Target, Set<Long>> ids = new EnumMap<>(BannerDestination.Target.class);
        for (Banner b : banners) {
            if (b.getDestinationType().needsTarget() && b.getDestinationId() != null) {
                ids.computeIfAbsent(b.getDestinationType().target(), k -> new HashSet<>()).add(b.getDestinationId());
            }
        }
        Set<Long> coachIds = ids.getOrDefault(BannerDestination.Target.COACH, Set.of());
        Set<Long> gymIds = ids.getOrDefault(BannerDestination.Target.GYM, Set.of());
        Set<Long> classIds = ids.getOrDefault(BannerDestination.Target.CLASS, Set.of());
        return new Targets(
                coachIds.isEmpty() ? Map.of() : bannerRepository.openCoaches(coachIds).stream()
                        .collect(Collectors.toMap(TargetOption::id, Function.identity())),
                gymIds.isEmpty() ? Map.of() : bannerRepository.openGyms(gymIds).stream()
                        .collect(Collectors.toMap(TargetOption::id, Function.identity())),
                classIds.isEmpty() ? Map.of() : bannerRepository.openClasses(classIds, LocalDate.now()).stream()
                        .collect(Collectors.toMap(ClassSchedule::getId, Function.identity())));
    }

    private static TargetOption classOption(ClassSchedule cs) {
        return new TargetOption(cs.getId(),
                cs.getClassName() + " — " + cs.getGym().getBusinessName(),
                cs.getClassDate() + " " + String.valueOf(cs.getStartTime()).substring(0, 5));
    }

    private AdminBannerResponse single(Banner b) {
        return toAdmin(b, resolve(List.of(b)), LocalDateTime.now());
    }

    private AdminBannerResponse toAdmin(Banner b, Targets targets, LocalDateTime now) {
        String visibility;
        if (b.getStatus() == BannerStatus.INACTIVE) visibility = "INACTIVE";
        else if (b.getStartsAt() != null && b.getStartsAt().isAfter(now)) visibility = "SCHEDULED";
        else if (b.getEndsAt() != null && b.getEndsAt().isBefore(now)) visibility = "EXPIRED";
        else if (!targets.isOpen(b)) visibility = "TARGET_UNAVAILABLE";
        else visibility = "LIVE";

        return new AdminBannerResponse(
                b.getId(), b.getAudience().name(), b.getLanguage().name(), b.getTitle(), b.getDescription(),
                files.urlOrInline(b.getImageFile(), b.getImage()), b.getCtaText(),
                b.getDestinationType().name(), b.getDestinationId(), targets.labelOf(b),
                targets.gymIdOf(b), b.getDisplayOrder(), b.getStatus().name(), visibility,
                b.getStartsAt(), b.getEndsAt(), b.getCreatedAt(), b.getUpdatedAt());
    }
}
