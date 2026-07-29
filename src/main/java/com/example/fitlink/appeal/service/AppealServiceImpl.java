package com.example.fitlink.appeal.service;

import com.example.fitlink.appeal.dto.AppealDtos.AppealResponse;
import com.example.fitlink.appeal.dto.AppealDtos.RespondAppealRequest;
import com.example.fitlink.appeal.dto.AppealDtos.SubmitAppealRequest;
import com.example.fitlink.appeal.model.Appeal;
import com.example.fitlink.appeal.model.AppealStatus;
import com.example.fitlink.appeal.repository.AppealRepository;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.user.model.User;
import com.example.fitlink.user.model.UserStatus;
import com.example.fitlink.user.repository.UserRepository;
import com.example.fitlink.user.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class AppealServiceImpl implements AppealService {

    private final AppealRepository appealRepository;
    private final UserRepository   userRepository;
    private final UserService      userService;

    @Override
    @Transactional
    public AppealResponse submit(Long userId, SubmitAppealRequest request) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + userId));
        if (user.getStatus() != UserStatus.SUSPENDED) {
            throw new ConflictException("Only a suspended account can submit an appeal.");
        }
        if (appealRepository.findPendingByUserId(userId).isPresent()) {
            throw new ConflictException("You already have an appeal pending review.");
        }
        Appeal appeal = appealRepository.save(Appeal.builder()
                .user(user)
                .reason(request.reason())
                .status(AppealStatus.PENDING)
                .build());
        return toResponse(appeal);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<AppealResponse> getLatestForUser(Long userId) {
        return appealRepository.findByUserIdOrderBySubmittedAtDesc(userId).stream()
                .findFirst()
                .map(this::toResponse);
    }

    @Override
    @Transactional(readOnly = true)
    public List<AppealResponse> listPending() {
        return appealRepository.findByStatusOrderBySubmittedAtAsc(AppealStatus.PENDING).stream()
                .map(this::toResponse)
                .toList();
    }

    @Override
    @Transactional
    public AppealResponse respond(Long appealId, RespondAppealRequest request) {
        Appeal appeal = appealRepository.findById(appealId)
                .orElseThrow(() -> new ResourceNotFoundException("Appeal not found: " + appealId));
        AppealStatus decision = AppealStatus.valueOf(request.decision().toUpperCase());
        appeal.setStatus(decision);
        appeal.setAdminNotes(request.adminNotes());
        appeal.setRespondedAt(LocalDateTime.now());
        Appeal saved = appealRepository.save(appeal);

        if (decision == AppealStatus.APPROVED) {
            userService.setUserStatus(appeal.getUser().getId(), "ACTIVE");
        }

        return toResponse(saved);
    }

    private AppealResponse toResponse(Appeal a) {
        return new AppealResponse(
                a.getId(),
                a.getUser().getId(),
                a.getUser().getFullName(),
                a.getUser().getEmail(),
                a.getReason(),
                a.getStatus().name(),
                a.getAdminNotes(),
                a.getSubmittedAt() == null ? null : a.getSubmittedAt().toString(),
                a.getRespondedAt() == null ? null : a.getRespondedAt().toString()
        );
    }
}
