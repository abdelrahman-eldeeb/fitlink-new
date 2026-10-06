package com.example.fitlink.gym.service;

import com.example.fitlink.auth.model.AuthenticatedUser;
import com.example.fitlink.common.exception.BadRequestException;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.common.validation.StoredDocumentPolicy;
import com.example.fitlink.file.model.FilePurpose;
import com.example.fitlink.file.model.StoredFile;
import com.example.fitlink.file.service.FileStorageService;
import com.example.fitlink.gym.dto.GymTourDtos.*;
import com.example.fitlink.gym.model.*;
import com.example.fitlink.gym.repository.GymAreaLinkRepository;
import com.example.fitlink.gym.repository.GymAreaRepository;
import com.example.fitlink.gym.repository.GymRepository;
import com.example.fitlink.gym.repository.GymTourRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * The 360° gym tour (US-28a/US-28b, rebuilt as phase_cb).
 *
 * <p>A tour is a graph: the gym's {@link GymArea}s are the scenes (one R2
 * panorama each), {@link GymAreaLink}s are the arrows drawn inside a scene that
 * walk the visitor into another, and {@link GymTour} says where a visitor lands
 * and whether anyone but admin and the gym may see it.
 *
 * <p>Tours are curated centrally: only admin writes them, under
 * {@code /api/admin/gyms/{gymId}/tour} (admin-only by route). Every write takes
 * the tour row's lock first and returns the whole tour, so the editor redraws
 * from one answer. Edits to a published tour are live at once; to rework one
 * privately, unpublish it first.
 *
 * <p>Visitors move only by arrow (there is no area list), so a tour is
 * published only when every area can be walked to from the start area, and an
 * edit to a published tour may not cut off an area visitors could reach
 * before. A new area added to a published tour is not reachable until an arrow
 * leads into it; until then nobody sees it.
 *
 * <p>Reading: a PUBLISHED tour is open to every signed-in role; a DRAFT only to
 * admin and the gym's own manager. Anyone else gets the same 404 as a gym with
 * no tour, so a draft's existence does not leak. A gym hidden from discovery is
 * refused before this runs (DiscoverabilityGuard).
 */
@Service
@RequiredArgsConstructor
public class GymTourService {

    /** A 360° panorama is equirectangular: twice as wide as it is tall. */
    static final double MIN_RATIO = 1.9, MAX_RATIO = 2.1;
    static final int MIN_PANORAMA_WIDTH = 2048;
    /** A thumbnail wider than this is a panorama sent twice, not a thumbnail. */
    static final int MAX_THUMBNAIL_WIDTH = 1024;
    private static final double TWO_PI = 2 * Math.PI;
    private static final double HALF_PI = Math.PI / 2;

    private final GymTourRepository tours;
    private final GymAreaRepository areas;
    private final GymAreaLinkRepository links;
    private final GymRepository gyms;
    private final FileStorageService files;

    // ── reading ─────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public GymTourResponse forViewer(Long gymId, AuthenticatedUser me) {
        GymTour tour = tours.findByGymId(gymId).orElse(null);
        boolean visible = tour != null
                && (tour.getStatus() == TourStatus.PUBLISHED || me.isAdmin() || managesGym(gymId, me));
        if (!visible || areas.countByGymId(gymId) == 0) {
            throw new ResourceNotFoundException("This gym has no 360° tour yet.");
        }
        return toResponse(gymId, tour);
    }

    /** Admin's editor: an empty DRAFT for a gym with no tour yet. */
    @Transactional(readOnly = true)
    public GymTourResponse forAdmin(Long gymId) {
        requireGym(gymId);
        return toResponse(gymId, tours.findByGymId(gymId).orElse(null));
    }

    // ── areas (scenes) ──────────────────────────────────────────────────────

    @Transactional
    public GymTourResponse addArea(Long gymId, CreateTourAreaRequest req) {
        GymTour tour = tours.findByGymIdForUpdate(gymId).orElse(null);
        Gym gym;
        if (tour == null) {
            // No tour row to lock yet: the gym row serialises two first uploads,
            // so the second finds the first's tour instead of hitting uq_gym_tours_gym.
            gym = gyms.findByIdForUpdate(gymId)
                    .orElseThrow(() -> new ResourceNotFoundException("Gym not found: " + gymId));
            tour = tours.findByGymIdForUpdate(gymId).orElse(null);
            if (tour == null) tour = tours.save(GymTour.builder().gym(gym).build());
        } else {
            gym = requireGym(gymId);
        }
        requirePanoramaShape(req.panoramaImage());
        Long owner = gym.getManager().getId();
        GymArea area = areas.save(GymArea.builder()
                .gym(gym)
                .areaName(req.areaName().trim())
                .panoramaFile(files.store(req.panoramaImage(), FilePurpose.GYM_PANORAMA, owner))
                .thumbnailFile(storeThumbnail(req.thumbnailImage(), owner))
                .orderIndex(areas.maxOrderIndex(gymId) + 1)
                .build());
        if (tour.getStartArea() == null) tour.setStartArea(area);
        return toResponse(gymId, tour);
    }

    @Transactional
    public GymTourResponse updateArea(Long gymId, Long areaId, UpdateTourAreaRequest req) {
        GymTour tour = lockTour(gymId);
        GymArea area = requireArea(gymId, areaId);
        Long owner = area.getGym().getManager().getId();

        if (req.areaName() != null) {
            if (req.areaName().isBlank()) throw new BadRequestException("Give this area a name.");
            area.setAreaName(req.areaName().trim());
        }
        String panorama = req.panoramaImage();
        if (panorama != null && !files.isUnchanged(area.getPanoramaFile(), area.getPanoramaImage(), panorama)) {
            if (!panorama.startsWith("data:")) {
                throw new BadRequestException("Panorama image must be uploaded as a picture, not given as a link.");
            }
            requirePanoramaShape(panorama);
            StoredFile previous = area.getPanoramaFile();
            area.setPanoramaFile(files.store(panorama, FilePurpose.GYM_PANORAMA, owner));
            area.setPanoramaImage(null);
            files.discard(previous);
            // The old thumbnail shows the old picture; a new one replaces it or none does.
            StoredFile oldThumb = area.getThumbnailFile();
            area.setThumbnailFile(storeThumbnail(req.thumbnailImage(), owner));
            files.discard(oldThumb);
        } else if (req.thumbnailImage() != null
                && !files.isUnchanged(area.getThumbnailFile(), null, req.thumbnailImage())) {
            StoredFile oldThumb = area.getThumbnailFile();
            area.setThumbnailFile(storeThumbnail(req.thumbnailImage(), owner));
            files.discard(oldThumb);
        }
        if (req.initialYaw() != null) area.setInitialYaw(normalizeYaw(req.initialYaw()));
        if (req.initialPitch() != null) area.setInitialPitch(requirePitch(req.initialPitch()));
        areas.save(area);
        return toResponse(gymId, tour);
    }

    @Transactional
    public GymTourResponse deleteArea(Long gymId, Long areaId) {
        GymTour tour = lockTour(gymId);
        GymArea area = requireArea(gymId, areaId);
        boolean wasStart = tour.getStartArea() != null && tour.getStartArea().getId().equals(areaId);
        GymArea next = !wasStart ? tour.getStartArea() : areas.findByGymIdOrderByOrderIndexAscIdAsc(gymId).stream()
                .filter(a -> !a.getId().equals(areaId)).findFirst().orElse(null);
        // Checked before anything is discarded: a refusal must leave R2 untouched.
        requireNoneCutOff(gymId, tour, next == null ? null : next.getId(),
                edges(gymId).stream().filter(e -> !e.from().equals(areaId) && !e.to().equals(areaId)).toList(),
                areaId);
        if (wasStart) {
            tour.setStartArea(next);
            // Nothing left to land in: a published tour goes back to draft.
            if (next == null) tour.setStatus(TourStatus.DRAFT);
            tours.saveAndFlush(tour);
        }
        files.discard(area.getPanoramaFile());
        files.discard(area.getThumbnailFile());
        areas.delete(area); // its hotspots, and hotspots leading to it, cascade at the DB level
        areas.flush();
        return toResponse(gymId, tour);
    }

    @Transactional
    public GymTourResponse setStartArea(Long gymId, Long areaId) {
        GymTour tour = lockTour(gymId);
        GymArea start = requireArea(gymId, areaId);
        requireNoneCutOff(gymId, tour, start.getId(), edges(gymId), null);
        tour.setStartArea(start);
        return toResponse(gymId, tour);
    }

    // ── hotspots ────────────────────────────────────────────────────────────

    @Transactional
    public GymTourResponse addLink(Long gymId, Long areaId, SaveTourLinkRequest req) {
        GymTour tour = lockTour(gymId);
        GymArea from = requireArea(gymId, areaId);
        GymArea to = requireTarget(gymId, from, req.toAreaId(), 0L);
        double yaw = normalizeYaw(req.yaw());
        double pitch = requirePitch(req.pitch());
        links.save(GymAreaLink.builder()
                .fromArea(from).toArea(to)
                .yaw(yaw).pitch(pitch)
                .label(blankToNull(req.label()))
                .build());
        if (Boolean.TRUE.equals(req.withReturn()) && !links.existsOther(to.getId(), from.getId(), 0L)) {
            // The way back, drawn behind the visitor: arriving through an arrow
            // keeps the heading walked in (TourViewer), so "behind" in the
            // destination is the same yaw turned half a circle. A guess that
            // holds when both panoramas were shot facing the same way — the
            // admin moves it when it does not.
            links.save(GymAreaLink.builder()
                    .fromArea(to).toArea(from)
                    .yaw(normalizeYaw(yaw + Math.PI)).pitch(pitch)
                    .build());
        }
        return toResponse(gymId, tour);
    }

    @Transactional
    public GymTourResponse updateLink(Long gymId, Long areaId, Long linkId, SaveTourLinkRequest req) {
        GymTour tour = lockTour(gymId);
        GymArea from = requireArea(gymId, areaId);
        GymAreaLink link = requireLink(areaId, linkId);
        GymArea to = requireTarget(gymId, from, req.toAreaId(), linkId);
        requireNoneCutOff(gymId, tour, startId(tour), edges(gymId).stream()
                .map(e -> e.id().equals(linkId) ? new Edge(linkId, e.from(), to.getId()) : e).toList(), null);
        link.setToArea(to);
        link.setYaw(normalizeYaw(req.yaw()));
        link.setPitch(requirePitch(req.pitch()));
        link.setLabel(blankToNull(req.label()));
        links.save(link);
        return toResponse(gymId, tour);
    }

    @Transactional
    public GymTourResponse deleteLink(Long gymId, Long areaId, Long linkId) {
        GymTour tour = lockTour(gymId);
        requireArea(gymId, areaId);
        GymAreaLink link = requireLink(areaId, linkId);
        requireNoneCutOff(gymId, tour, startId(tour),
                edges(gymId).stream().filter(e -> !e.id().equals(linkId)).toList(), null);
        links.delete(link);
        links.flush();
        return toResponse(gymId, tour);
    }

    // ── the tour as a whole ─────────────────────────────────────────────────

    /** Refused unless a visitor would land somewhere real, every arrow leads
     *  inside this gym, and every area can be walked to from the start. */
    @Transactional
    public GymTourResponse publish(Long gymId) {
        GymTour tour = lockTour(gymId);
        List<GymArea> all = areas.findByGymIdOrderByOrderIndexAscIdAsc(gymId);
        if (all.isEmpty()) {
            throw new ConflictException("Add at least one panorama before publishing.");
        }
        if (tour.getStartArea() == null || !tour.getStartArea().getGym().getId().equals(gymId)) {
            throw new ConflictException("Choose the area visitors start in before publishing.");
        }
        for (GymArea a : all) {
            if (a.getPanoramaFile() == null && (a.getPanoramaImage() == null || a.getPanoramaImage().isBlank())) {
                throw new ConflictException("\"" + a.getAreaName() + "\" has no panorama. Replace or delete it before publishing.");
            }
            if (a.getPanoramaFile() != null && a.getPanoramaFile().getBytesRemovedAt() != null) {
                throw new ConflictException("\"" + a.getAreaName() + "\"'s panorama is missing. Replace it before publishing.");
            }
        }
        if (links.countCrossGym(gymId) > 0) {
            throw new ConflictException("An arrow in this tour leads outside this gym. Remove it before publishing.");
        }
        Set<Long> reached = reachable(tour.getStartArea().getId(), edges(gymId));
        List<String> cutOff = all.stream().filter(a -> !reached.contains(a.getId())).map(GymArea::getAreaName).toList();
        if (!cutOff.isEmpty()) {
            throw new ConflictException("Visitors can't reach " + quoted(cutOff) + " from "
                    + quoted(List.of(tour.getStartArea().getAreaName())) + ". Add an arrow into "
                    + (cutOff.size() == 1 ? "it" : "each") + " before publishing.");
        }
        tour.setStatus(TourStatus.PUBLISHED);
        tour.setPublishedAt(LocalDateTime.now());
        return toResponse(gymId, tour);
    }

    @Transactional
    public GymTourResponse unpublish(Long gymId) {
        GymTour tour = lockTour(gymId);
        tour.setStatus(TourStatus.DRAFT);
        return toResponse(gymId, tour);
    }

    /** Removes the whole tour: every area, its panorama and thumbnail in R2,
     *  every arrow, and the tour row. */
    @Transactional
    public void deleteTour(Long gymId) {
        GymTour tour = lockTour(gymId);
        tour.setStartArea(null);
        tour.setStatus(TourStatus.DRAFT);
        tours.saveAndFlush(tour);
        for (GymArea a : areas.findByGymIdOrderByOrderIndexAscIdAsc(gymId)) {
            files.discard(a.getPanoramaFile());
            files.discard(a.getThumbnailFile());
            areas.delete(a);
        }
        areas.flush();
        tours.delete(tour);
    }

    // ── connectivity ────────────────────────────────────────────────────────

    /** One arrow, as ids: what the reachability checks walk. */
    record Edge(Long id, Long from, Long to) {}

    private List<Edge> edges(Long gymId) {
        return links.findEdgesByGymId(gymId).stream()
                .map(r -> new Edge((Long) r[0], (Long) r[1], (Long) r[2])).toList();
    }

    /** Every area a visitor can walk to from {@code startId}, the start included. */
    static Set<Long> reachable(Long startId, Collection<Edge> edges) {
        Set<Long> seen = new HashSet<>();
        if (startId == null) return seen;
        Map<Long, List<Long>> out = new HashMap<>();
        for (Edge e : edges) out.computeIfAbsent(e.from(), k -> new ArrayList<>()).add(e.to());
        Deque<Long> queue = new ArrayDeque<>(List.of(startId));
        seen.add(startId);
        while (!queue.isEmpty()) {
            for (Long next : out.getOrDefault(queue.poll(), List.of())) {
                if (seen.add(next)) queue.add(next);
            }
        }
        return seen;
    }

    /**
     * On a published tour, refuses an edit (described as the start and arrows
     * it would leave) that cuts visitors off from an area they can reach now.
     * Areas already out of reach — a new one with no arrow in yet, or a tour
     * published before this rule — don't block anything. A draft is free.
     */
    private void requireNoneCutOff(Long gymId, GymTour tour, Long startAfter, List<Edge> edgesAfter, Long deletedAreaId) {
        if (tour.getStatus() != TourStatus.PUBLISHED) return;
        Set<Long> before = reachable(startId(tour), edges(gymId));
        if (deletedAreaId != null) before.remove(deletedAreaId);
        if (before.isEmpty()) return; // deleting the last area: the tour drops to draft
        Set<Long> after = reachable(startAfter, edgesAfter);
        List<String> cutOff = areas.findByGymIdOrderByOrderIndexAscIdAsc(gymId).stream()
                .filter(a -> before.contains(a.getId()) && !after.contains(a.getId()))
                .map(GymArea::getAreaName).toList();
        if (!cutOff.isEmpty()) {
            throw new ConflictException("Visitors would have no way into " + quoted(cutOff)
                    + ". Add another arrow into " + (cutOff.size() == 1 ? "it" : "them")
                    + " first, or unpublish the tour to rework it.");
        }
    }

    private static Long startId(GymTour tour) {
        return tour.getStartArea() == null ? null : tour.getStartArea().getId();
    }

    private static String quoted(List<String> names) {
        return names.stream().map(n -> "\"" + n + "\"").collect(Collectors.joining(", "));
    }

    // ── helpers ─────────────────────────────────────────────────────────────

    private Gym requireGym(Long gymId) {
        return gyms.findById(gymId)
                .orElseThrow(() -> new ResourceNotFoundException("Gym not found: " + gymId));
    }

    private GymTour lockTour(Long gymId) {
        return tours.findByGymIdForUpdate(gymId).orElseThrow(() -> {
            requireGym(gymId);
            return new ResourceNotFoundException("This gym has no 360° tour yet.");
        });
    }

    private GymArea requireArea(Long gymId, Long areaId) {
        GymArea area = areas.findById(areaId)
                .orElseThrow(() -> new ResourceNotFoundException("Tour area not found: " + areaId));
        if (!area.getGym().getId().equals(gymId))
            throw new ResourceNotFoundException("Tour area not found: " + areaId);
        return area;
    }

    private GymAreaLink requireLink(Long areaId, Long linkId) {
        GymAreaLink link = links.findById(linkId)
                .orElseThrow(() -> new ResourceNotFoundException("Tour arrow not found: " + linkId));
        if (!link.getFromArea().getId().equals(areaId))
            throw new ResourceNotFoundException("Tour arrow not found: " + linkId);
        return link;
    }

    /** Same gym, not the area itself, and not a second arrow to the same place. */
    private GymArea requireTarget(Long gymId, GymArea from, Long toAreaId, Long exceptLinkId) {
        GymArea to = requireArea(gymId, toAreaId);
        if (to.getId().equals(from.getId()))
            throw new BadRequestException("An arrow can't lead to the area it is in.");
        if (links.existsOther(from.getId(), to.getId(), exceptLinkId))
            throw new ConflictException("\"" + from.getAreaName() + "\" already has an arrow to \""
                    + to.getAreaName() + "\". Move that one instead.");
        return to;
    }

    private boolean managesGym(Long gymId, AuthenticatedUser me) {
        return me.userId() != null && gyms.findById(gymId)
                .map(g -> g.getManager() != null && me.userId().equals(g.getManager().getId()))
                .orElse(false);
    }

    /**
     * Equirectangular or refused. Checked on the bytes, not trusted from the
     * browser — whose own check exists only to say it sooner. The shape can
     * only be read from a JPEG or PNG header, so those are the two accepted
     * (the screens always send JPEG, whatever was picked).
     */
    private static void requirePanoramaShape(String dataUrl) {
        StoredDocumentPolicy.validate(dataUrl, "Panorama image");
        int[] wh = requireReadableSize(dataUrl, "Panorama image");
        double ratio = (double) wh[0] / wh[1];
        if (ratio < MIN_RATIO || ratio > MAX_RATIO) {
            throw new BadRequestException("That image is " + wh[0] + " × " + wh[1]
                    + ". A 360° panorama must be equirectangular — twice as wide as it is tall.");
        }
        if (wh[0] < MIN_PANORAMA_WIDTH) {
            throw new BadRequestException("That panorama is " + wh[0] + " × " + wh[1]
                    + ". It needs to be at least " + MIN_PANORAMA_WIDTH + " pixels wide.");
        }
    }

    private StoredFile storeThumbnail(String dataUrl, Long owner) {
        if (dataUrl == null || dataUrl.isBlank()) return null;
        if (!dataUrl.startsWith("data:"))
            throw new BadRequestException("Thumbnail must be uploaded as a picture, not given as a link.");
        StoredDocumentPolicy.validate(dataUrl, "Thumbnail");
        int[] wh = requireReadableSize(dataUrl, "Thumbnail");
        if (wh[0] > MAX_THUMBNAIL_WIDTH)
            throw new BadRequestException("A thumbnail can be at most " + MAX_THUMBNAIL_WIDTH + " pixels wide.");
        return files.store(dataUrl, FilePurpose.GYM_PANORAMA, owner);
    }

    private static int[] requireReadableSize(String dataUrl, String field) {
        int[] wh = StoredDocumentPolicy.imageDimensions(dataUrl);
        if (wh == null) throw new BadRequestException(field + " must be a JPEG or PNG picture.");
        return wh;
    }

    /** Any finite angle, folded into [0, 2π). */
    static double normalizeYaw(Double yaw) {
        if (yaw == null || !Double.isFinite(yaw)) throw new BadRequestException("Place the arrow on the panorama.");
        double y = yaw % TWO_PI;
        if (y < 0) y += TWO_PI;
        return y >= TWO_PI ? 0 : y;
    }

    static double requirePitch(Double pitch) {
        if (pitch == null || !Double.isFinite(pitch) || pitch < -HALF_PI || pitch > HALF_PI)
            throw new BadRequestException("Pitch must be between straight down and straight up.");
        return pitch;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private GymTourResponse toResponse(Long gymId, GymTour tour) {
        List<GymArea> all = areas.findByGymIdOrderByOrderIndexAscIdAsc(gymId);
        Map<Long, List<TourLinkResponse>> byArea = links.findByGymId(gymId).stream()
                .collect(Collectors.groupingBy(l -> l.getFromArea().getId(), LinkedHashMap::new,
                        Collectors.mapping(l -> new TourLinkResponse(l.getId(), l.getToArea().getId(),
                                l.getToArea().getAreaName(), l.getYaw(), l.getPitch(), l.getLabel()),
                                Collectors.toList())));
        List<TourAreaResponse> areaResponses = all.stream().map(a -> new TourAreaResponse(
                a.getId(), a.getAreaName(),
                files.urlOrInline(a.getPanoramaFile(), a.getPanoramaImage()),
                files.url(a.getThumbnailFile()),
                a.getInitialYaw(), a.getInitialPitch(), a.getOrderIndex(),
                byArea.getOrDefault(a.getId(), List.of()))).toList();
        if (tour == null) {
            return new GymTourResponse(null, gymId, TourStatus.DRAFT, null, null, areaResponses);
        }
        return new GymTourResponse(tour.getId(), gymId, tour.getStatus(),
                tour.getStartArea() == null ? null : tour.getStartArea().getId(),
                tour.getPublishedAt(), areaResponses);
    }
}
