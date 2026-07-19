package com.example.fitlink.user.service;

import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.user.dto.UserDtos.ClientDetailResponse;
import com.example.fitlink.user.dto.UserDtos.ClientProfileResponse;
import com.example.fitlink.user.dto.UserDtos.UpdateBasicProfileRequest;
import com.example.fitlink.user.dto.UserDtos.UpdateClientProfileRequest;
import com.example.fitlink.user.dto.UserDtos.UserResponse;
import com.example.fitlink.user.model.ClientProfile;
import com.example.fitlink.user.model.User;
import com.example.fitlink.user.repository.ClientProfileRepository;
import com.example.fitlink.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** US-02 profile updates (split: dateOfBirth is generic to all roles via
 *  updateBasicProfile; gender is client-only via updateClientProfile) plus
 *  the US-10a admin "list everyone" support method. */
@Service
@RequiredArgsConstructor
public class UserServiceImpl implements UserService {

    private final UserRepository userRepository;
    private final ClientProfileRepository clientProfileRepository;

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
        return new ClientProfileResponse(profile.getId(), userId, profile.getGender(), profile.getCreditBalance());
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
                profile.getUser().getPhoneNumber()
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
        clientProfileRepository.save(profile);
    }

    @Override
    @Transactional(readOnly = true)
    public List<UserResponse> listAll() {
        // findAll() returns every User; .stream().map(...).toList() converts
        // each entity to its DTO shape before it ever reaches a controller.
        return userRepository.findAll().stream().map(this::toUserResponse).toList();
    }

    private User findUser(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + userId));
    }

    private UserResponse toUserResponse(User user) {
        return new UserResponse(
                user.getId(),
                user.getEmail(),
                user.getFullName(),
                user.getRole().name(),
                user.getStatus().name(),
                user.getDateOfBirth()
        );
    }
}
