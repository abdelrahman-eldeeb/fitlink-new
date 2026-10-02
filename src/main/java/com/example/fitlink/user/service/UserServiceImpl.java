package com.example.fitlink.user.service;

import com.example.fitlink.user.model.UserRole;
import com.example.fitlink.auth.model.AuthenticatedUser;
import com.example.fitlink.common.util.ApprovalGate;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.gym.model.Gym;
import com.example.fitlink.gym.repository.GymRepository;
import com.example.fitlink.specialty.model.Specialty;
import com.example.fitlink.specialty.repository.SpecialtyRepository;
import com.example.fitlink.user.dto.UserDtos.ClientDetailResponse;
import com.example.fitlink.user.dto.UserDtos.ClientProfileResponse;
import com.example.fitlink.user.dto.UserDtos.UpdateBasicProfileRequest;
import com.example.fitlink.user.dto.UserDtos.UpdateClientFitnessGoalsRequest;
import com.example.fitlink.pkg.service.ClientPackageService;
import com.example.fitlink.user.dto.UserDtos.TrainingBackgroundEntry;
import com.example.fitlink.user.repository.ClientTrainingGymRepository;
import com.example.fitlink.user.repository.ClientPreviousTrainerRepository;
import com.example.fitlink.user.model.ClientTrainingGym;
import com.example.fitlink.user.model.ClientPreviousTrainer;
import com.example.fitlink.user.dto.UserDtos.UpdateClientProfileRequest;
import com.example.fitlink.user.dto.UserDtos.SuspendUserRequest;
import com.example.fitlink.user.dto.UserDtos.UserResponse;
import com.example.fitlink.user.model.ClientProfile;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.model.User;
import com.example.fitlink.user.model.UserStatus;
import com.example.fitlink.user.repository.ClientProfileRepository;
import com.example.fitlink.user.repository.CoachProfileRepository;
import com.example.fitlink.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** US-02 profile updates (split: dateOfBirth is generic to all roles via
 *  updateBasicProfile; gender is client-only via updateClientProfile) plus
 *  the US-10a admin "list everyone" support method. */
@Service
@RequiredArgsConstructor
public class UserServiceImpl implements UserService {

    private final UserRepository userRepository;
    private final ClientProfileRepository clientProfileRepository;
    private final CoachProfileRepository coachProfileRepository;
    private final GymRepository gymRepository;
    private final SpecialtyRepository specialtyRepository;
    private final SuspensionCascadeService suspensionCascadeService;
    private final com.example.fitlink.common.notification.NotificationService notificationService;
    private final ClientPackageService clientPackageService;
    private final ClientPreviousTrainerRepository previousTrainerRepository;
    private final ClientTrainingGymRepository     trainingGymRepository;
    private final com.example.fitlink.auth.service.SessionOwnership sessionOwnership;
    private final com.example.fitlink.auth.repository.AccessLinkRepository accessLinkRepository;
    private final com.example.fitlink.auth.web.ClientContact clientContact;
    private final com.example.fitlink.appeal.repository.AppealRepository appealRepository;

    @Override
    @Transactional(readOnly = true)
    public UserResponse getUser(Long userId) {
        return toUserResponse(findUser(userId));
    }

    @Override
    @Transactional(readOnly = true)
    public ClientProfileResponse getClientProfile(Long userId) {
        ClientProfile profile = clientProfileRepository.findByUserId(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Client profile not found for user " + userId));
        return toClientProfileResponse(profile, userId);
    }

    @Override
    @Transactional(readOnly = true)
    public ClientDetailResponse getClientDetail(Long clientProfileId) {
        ClientProfile profile = clientProfileRepository.findById(clientProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Client not found: " + clientProfileId));
        // A coach may open a prospective client who is open to inquiries
        // (OwnershipGuard). Contact details and birth date wait until the
        // client has bought from them (owner, 2026-09-18).
        boolean contactUnlocked = hasBoughtFrom(sessionOwnership.current(), profile.getId())
                || profile.getUser().getId().equals(sessionOwnership.current().userId());
        return new ClientDetailResponse(
                profile.getId(),
                profile.getUser().getFullName(),
                profile.getGender(),
                contactUnlocked ? profile.getUser().getDateOfBirth() : null,
                contactUnlocked ? profile.getUser().getPhoneNumber() : null,
                trainersFor(profile.getId()),
                gymsFor(profile.getId()),
                clientContact.readOnly(profile.getId())
        );
    }

    @Override
    @Transactional
    public void updateBasicProfile(Long userId, UpdateBasicProfileRequest request) {
        // Load, mutate, save - the standard JPA update pattern. There's no
        // separate "UPDATE" SQL we write; calling save() on an entity that
        // already has an id makes Hibernate issue an UPDATE instead of INSERT.
        User user = findUser(userId);
        user.setDateOfBirth(request.dateOfBirth());
        userRepository.save(user);
    }

    @Override
    @Transactional
    public void updateClientProfile(Long userId, UpdateClientProfileRequest request) {
        ClientProfile profile = clientProfileRepository.findByUserId(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Client profile not found for user " + userId));

        profile.setGender(request.gender());
        // Null leaves the setting as it is, like the training background
        // below. Writing it through failed the NOT NULL column with a 500 —
        // and "open" is never a safe thing to guess.
        if (request.blockCoachInquiries() != null) {
            profile.setBlockCoachInquiries(request.blockCoachInquiries());
        }
        profile.setCity(request.city());
        if (request.avatarKey() != null) {
            profile.setAvatarKey(request.avatarKey());
        }

        clientProfileRepository.save(profile);
        replaceTrainingBackground(profile, request);
    }

    @Override
    @Transactional
    public ClientProfileResponse updateClientFitnessGoals(Long userId, UpdateClientFitnessGoalsRequest request) {
        ClientProfile profile = clientProfileRepository.findByUserId(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Client profile not found for user " + userId));
        Set<Specialty> goals = request.specialtyIds() == null
                ? new java.util.HashSet<>()
                : new java.util.HashSet<>(specialtyRepository.findAllById(request.specialtyIds()));
        profile.setFitnessGoals(goals);
        return toClientProfileResponse(clientProfileRepository.save(profile), userId);
    }

    private boolean hasBoughtFrom(AuthenticatedUser me, Long clientProfileId) {
        if (me.isAdmin()) return true;
        if (me.role() == UserRole.COACH) {
            // A class place only until the class ends (owner, 2026-09-19).
            java.time.LocalDateTime now = java.time.LocalDateTime.now();
            Long n = accessLinkRepository.purchasesFromCoach(me.userId(), clientProfileId,
                    now.toLocalDate(), now.toLocalTime());
            return n != null && n > 0;
        }
        if (me.role() == UserRole.GYM_MANAGER) {
            // Cancelled purchases no longer count here either (owner, 2026-09-18).
            Long n = accessLinkRepository.purchasesAtGym(me.userId(), clientProfileId);
            return n != null && n > 0;
        }
        return false;
    }

    @Override
    @Transactional(readOnly = true)
    public List<ClientDetailResponse> searchClients(String search, String gender) {
        String trimmed = search == null ? "" : search.trim();
        String namePattern = trimmed.toLowerCase() + "%";
        AuthenticatedUser me = sessionOwnership.current();
        if (me.role() == UserRole.COACH) {
            coachProfileRepository.findByUserId(me.userId())
                    .ifPresent(coach -> ApprovalGate.requireApproved(coach, "browse clients"));
        }
        if (me.role() == UserRole.GYM_MANAGER) {
            // RV-03: the same gate for a gym still awaiting approval.
            gymRepository.findByManagerId(me.userId())
                    .ifPresent(gym -> ApprovalGate.requireApproved(gym, "browse clients"));
        }
        // Privacy rules for the directory (audit 2026-09-18, FL-06; owner the
        // same day). It used to list every client with their phone number and
        // date of birth to any coach or gym, including clients who had asked
        // not to be approached. Now: a client who blocked introductions is not
        // listed; date of birth is never sent; the phone number is sent only
        // once the client has bought from this coach (a session, class place or
        // package) or from this gym.
        return clientProfileRepository.search(trimmed, namePattern, gender).stream()
                .filter(c -> !Boolean.TRUE.equals(c.getBlockCoachInquiries()))
                // Browse is for finding clients to take on. Anyone already on an
                // active package is committed to a coach, so they're not a lead —
                // they'd only be reachable to poach.
                .filter(c -> !clientPackageService.hasAnyActivePackage(c.getId()))
                .sorted((a, b) -> a.getUser().getFullName().compareToIgnoreCase(b.getUser().getFullName()))
                .map(profile -> new ClientDetailResponse(
                        profile.getId(),
                        profile.getUser().getFullName(),
                        profile.getGender(),
                        null,
                        hasBoughtFrom(me, profile.getId()) ? profile.getUser().getPhoneNumber() : null,
                        trainersFor(profile.getId()),
                        gymsFor(profile.getId()),
                        null
                ))
                .toList();
    }

    /** Replace-all, and only when the caller actually sent a list — a null
     *  means "not editing these", so an older client can't silently wipe them. */
    private void replaceTrainingBackground(ClientProfile profile, UpdateClientProfileRequest request) {
        if (request.previousTrainers() != null) {
            previousTrainerRepository.deleteByClientId(profile.getId());
            for (TrainingBackgroundEntry e : request.previousTrainers()) {
                if (e.id() == null && (e.name() == null || e.name().isBlank())) continue;
                previousTrainerRepository.save(ClientPreviousTrainer.builder()
                        .client(profile)
                        .coach(e.id() == null ? null : coachProfileRepository.findById(e.id())
                                .orElseThrow(() -> new ResourceNotFoundException("Coach not found: " + e.id())))
                        .otherName(e.id() == null ? e.name().trim() : null)
                        .build());
            }
        }
        if (request.trainingGyms() != null) {
            trainingGymRepository.deleteByClientId(profile.getId());
            for (TrainingBackgroundEntry e : request.trainingGyms()) {
                if (e.id() == null && (e.name() == null || e.name().isBlank())) continue;
                trainingGymRepository.save(ClientTrainingGym.builder()
                        .client(profile)
                        .gym(e.id() == null ? null : gymRepository.findById(e.id())
                                .orElseThrow(() -> new ResourceNotFoundException("Gym not found: " + e.id())))
                        .otherName(e.id() == null ? e.name().trim() : null)
                        .build());
            }
        }
    }

    private List<TrainingBackgroundEntry> trainersFor(Long clientProfileId) {
        return previousTrainerRepository.findByClientId(clientProfileId).stream()
                .map(t -> new TrainingBackgroundEntry(
                        t.getCoach() == null ? null : t.getCoach().getId(), t.displayName()))
                .toList();
    }

    private List<TrainingBackgroundEntry> gymsFor(Long clientProfileId) {
        return trainingGymRepository.findByClientId(clientProfileId).stream()
                .map(g -> new TrainingBackgroundEntry(
                        g.getGym() == null ? null : g.getGym().getId(), g.displayName()))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<UserResponse> listAll() {
        // findAll() returns every User; .stream().map(...).toList() converts
        // each entity to its DTO shape before it ever reaches a controller.
        return userRepository.findAll().stream().map(this::toUserResponse).toList();
    }

    @Override
    @Transactional
    public UserResponse setUserStatus(Long userId, String status) {
        User user = findUser(userId);
        UserStatus newStatus = UserStatus.valueOf(status.toUpperCase());
        // Every suspension carries a reason — it is what the account sees and
        // appeals against (owner decision 2026-09-20) — and this route has
        // nowhere to take one. Suspending goes through suspendUser().
        if (newStatus == UserStatus.SUSPENDED && user.getStatus() != UserStatus.SUSPENDED) {
            throw new com.example.fitlink.common.exception.BadRequestException(
                    "Suspend an account with a reason, through the suspend action.");
        }
        boolean reinstated = user.getStatus() == UserStatus.SUSPENDED && newStatus == UserStatus.ACTIVE;
        user.setStatus(newStatus);
        if (newStatus == UserStatus.ACTIVE) {
            // Reactivating clears the suspension record and resets the report
            // count - a clean slate rather than carrying old reports forward.
            user.setSuspensionReason(null);
            user.setSuspendedUntil(null);
            user.setSuspendedAt(null);
            user.setAutoSuspended(false);
            user.setReportCount(0);
        }
        User saved = userRepository.save(user);
        // An appeal still open is moot once the suspension is over — an appeal
        // being approved is marked APPROVED before it calls this, so only one
        // that nobody decided is closed here.
        if (reinstated) appealRepository.closePendingForUser(saved.getId(), LocalDateTime.now());
        // suspendUser() cascades but this route did not, so the same admin
        // action left every session row alive depending on which endpoint was
        // used. Not exploitable — authenticate() re-checks status on every
        // request, so the suspended person is refused either way — but the
        // rows lingered in liveSessionsFor() and "suspended" meant two
        // different things in the database. One suspension, one behaviour.
        if (newStatus == UserStatus.SUSPENDED) {
            suspensionCascadeService.cascadeForUser(saved);
        }
        if (reinstated) {
            suspensionCascadeService.onReinstated(saved);
        }
        return toUserResponse(saved);
    }

    @Override
    @Transactional
    public UserResponse suspendUser(Long userId, SuspendUserRequest request) {
        User user = findUser(userId);
        if (request.reason() == null || request.reason().isBlank()) {
            throw new com.example.fitlink.common.exception.BadRequestException(
                    "Say why the account is being suspended — the account sees this and can appeal it.");
        }
        if (request.reason().trim().length() > 500) {
            throw new com.example.fitlink.common.exception.BadRequestException(
                    "A suspension reason can be at most 500 characters.");
        }
        if (user.getStatus() != UserStatus.SUSPENDED) user.setSuspendedAt(LocalDateTime.now());
        user.setStatus(UserStatus.SUSPENDED);
        user.setSuspensionReason(request.reason().trim());
        user.setSuspendedUntil(request.durationDays() == null
                ? null : LocalDateTime.now().plusDays(request.durationDays()));
        user.setAutoSuspended(false);
        User saved = userRepository.save(user);
        suspensionCascadeService.cascadeForUser(saved);

        // The cascade cancels their bookings and pulls their listings; without
        // this the user watches all of that happen with no explanation. Written
        // after the cascade so a failure there means no misleading message.
        String until = saved.getSuspendedUntil() == null
                ? "" : " until " + saved.getSuspendedUntil().toLocalDate();
        notificationService.notify(saved.getId(),
                "Your account is suspended",
                "An admin suspended your account" + until + ": " + request.reason(),
                saved.getSuspendedUntil() == null
                        ? "account.suspendedIndefinite" : "account.suspendedUntil",
                saved.getSuspendedUntil() == null
                        ? Map.of("reason", String.valueOf(request.reason()))
                        : Map.of("reason", String.valueOf(request.reason()),
                                 "date", saved.getSuspendedUntil().toLocalDate().toString()));

        return toUserResponse(saved);
    }

    private User findUser(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + userId));
    }

    private ClientProfileResponse toClientProfileResponse(ClientProfile profile, Long userId) {
        List<Specialty> goals = profile.getFitnessGoals() == null ? List.of() : profile.getFitnessGoals().stream()
                .sorted((a, b) -> a.getName().compareToIgnoreCase(b.getName())).toList();
        return new ClientProfileResponse(
                profile.getId(),
                userId,
                profile.getGender(),
                profile.getCreditBalance(),
                profile.getBlockCoachInquiries(),
                goals.stream().map(Specialty::getId).toList(),
                goals.stream().map(Specialty::getName).toList(),
                profile.getCity(),
                trainersFor(profile.getId()),
                gymsFor(profile.getId()),
                profile.getAvatarKey()
        );
    }

    private UserResponse toUserResponse(User user) {
        return new UserResponse(
                user.getId(),
                user.getEmail(),
                user.getFullName(),
                user.getRole().name(),
                user.getStatus().name(),
                user.getDateOfBirth(),
                user.getSuspensionReason(),
                user.getSuspendedUntil() == null ? null : user.getSuspendedUntil().toString(),
                user.getAutoSuspended()
        );
    }
}
