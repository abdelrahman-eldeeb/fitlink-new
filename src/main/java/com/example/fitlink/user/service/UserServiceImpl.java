package com.example.fitlink.user.service;

import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.gym.model.Gym;
import com.example.fitlink.gym.repository.GymRepository;
import com.example.fitlink.specialty.model.Specialty;
import com.example.fitlink.specialty.repository.SpecialtyRepository;
import com.example.fitlink.user.dto.UserDtos.ClientDetailResponse;
import com.example.fitlink.user.dto.UserDtos.ClientProfileResponse;
import com.example.fitlink.user.dto.UserDtos.UpdateBasicProfileRequest;
import com.example.fitlink.user.dto.UserDtos.UpdateClientFitnessGoalsRequest;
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
        return new ClientDetailResponse(
                profile.getId(),
                profile.getUser().getFullName(),
                profile.getGender(),
                profile.getUser().getDateOfBirth(),
                profile.getUser().getPhoneNumber(),
                profile.getPreviousCoach() == null ? null : profile.getPreviousCoach().getUser().getFullName(),
                profile.getPreviousTrainerOther(),
                profile.getTrainsAtGym() == null ? null : profile.getTrainsAtGym().getBusinessName(),
                profile.getTrainsAtGymOther()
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

        if (request.previousCoachId() != null) {
            CoachProfile coach = coachProfileRepository.findById(request.previousCoachId())
                    .orElseThrow(() -> new ResourceNotFoundException("Coach not found: " + request.previousCoachId()));
            profile.setPreviousCoach(coach);
            profile.setPreviousTrainerOther(null);
        } else {
            profile.setPreviousCoach(null);
            profile.setPreviousTrainerOther(request.previousTrainerOther());
        }

        if (request.trainsAtGymId() != null) {
            Gym gym = gymRepository.findById(request.trainsAtGymId())
                    .orElseThrow(() -> new ResourceNotFoundException("Gym not found: " + request.trainsAtGymId()));
            profile.setTrainsAtGym(gym);
            profile.setTrainsAtGymOther(null);
        } else {
            profile.setTrainsAtGym(null);
            profile.setTrainsAtGymOther(request.trainsAtGymOther());
        }

        profile.setBlockCoachInquiries(request.blockCoachInquiries());
        profile.setCity(request.city());

        clientProfileRepository.save(profile);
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

    @Override
    @Transactional(readOnly = true)
    public List<ClientDetailResponse> searchClients(String search, String gender) {
        String trimmed = search == null ? "" : search.trim();
        String namePattern = trimmed.toLowerCase() + "%";
        return clientProfileRepository.search(trimmed, namePattern, gender).stream()
                .sorted((a, b) -> a.getUser().getFullName().compareToIgnoreCase(b.getUser().getFullName()))
                .map(profile -> new ClientDetailResponse(
                        profile.getId(),
                        profile.getUser().getFullName(),
                        profile.getGender(),
                        profile.getUser().getDateOfBirth(),
                        profile.getUser().getPhoneNumber(),
                        profile.getPreviousCoach() == null ? null : profile.getPreviousCoach().getUser().getFullName(),
                        profile.getPreviousTrainerOther(),
                        profile.getTrainsAtGym() == null ? null : profile.getTrainsAtGym().getBusinessName(),
                        profile.getTrainsAtGymOther()
                ))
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
        user.setStatus(newStatus);
        if (newStatus == UserStatus.ACTIVE) {
            // Reactivating clears the suspension record and resets the report
            // count - a clean slate rather than carrying old reports forward.
            user.setSuspensionReason(null);
            user.setSuspendedUntil(null);
            user.setAutoSuspended(false);
            user.setReportCount(0);
        }
        return toUserResponse(userRepository.save(user));
    }

    @Override
    @Transactional
    public UserResponse suspendUser(Long userId, SuspendUserRequest request) {
        User user = findUser(userId);
        user.setStatus(UserStatus.SUSPENDED);
        user.setSuspensionReason(request.reason());
        user.setSuspendedUntil(request.durationDays() == null
                ? null : LocalDateTime.now().plusDays(request.durationDays()));
        user.setAutoSuspended(false);
        User saved = userRepository.save(user);
        suspensionCascadeService.cascadeForUser(saved);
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
                profile.getPreviousCoach() == null ? null : profile.getPreviousCoach().getId(),
                profile.getPreviousCoach() == null ? null : profile.getPreviousCoach().getUser().getFullName(),
                profile.getPreviousTrainerOther(),
                profile.getTrainsAtGym() == null ? null : profile.getTrainsAtGym().getId(),
                profile.getTrainsAtGym() == null ? null : profile.getTrainsAtGym().getBusinessName(),
                profile.getTrainsAtGymOther(),
                profile.getBlockCoachInquiries(),
                goals.stream().map(Specialty::getId).toList(),
                goals.stream().map(Specialty::getName).toList(),
                profile.getCity()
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
