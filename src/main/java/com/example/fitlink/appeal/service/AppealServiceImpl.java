package com.example.fitlink.appeal.service;

import com.example.fitlink.appeal.dto.AppealDtos.AdminAppealResponse;
import com.example.fitlink.appeal.dto.AppealDtos.AppealResponse;
import com.example.fitlink.appeal.dto.AppealDtos.RespondAppealRequest;
import com.example.fitlink.appeal.dto.AppealDtos.SubmitAppealRequest;
import com.example.fitlink.appeal.model.Appeal;
import com.example.fitlink.appeal.model.AppealStatus;
import com.example.fitlink.appeal.repository.AppealRepository;
import com.example.fitlink.common.exception.BadRequestException;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.common.notification.NotificationService;
import com.example.fitlink.user.model.User;
import com.example.fitlink.user.model.UserStatus;
import com.example.fitlink.user.repository.UserRepository;
import com.example.fitlink.user.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class AppealServiceImpl implements AppealService {

    private final AppealRepository    appealRepository;
    private final UserRepository      userRepository;
    private final UserService         userService;
    private final NotificationService notificationService;

    @Override
    @Transactional
    public AppealResponse submit(Long userId, SubmitAppealRequest request) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + userId));
        if (user.getStatus() != UserStatus.SUSPENDED) {
            throw new ConflictException("Only a suspended account can submit an appeal.");
        }
        if (appealRepository.findPendingByUserId(userId).isPresent()) {
            throw new ConflictException("You already have an appeal waiting for review.");
        }
        // One appeal per suspension (owner decision 2026-09-20): a decided
        // appeal ends it, and only a later suspension — with a later
        // suspendedAt — opens another. Suspensions from before suspendedAt
        // existed have none, so any earlier appeal at all counts as theirs.
        LocalDateTime since = user.getSuspendedAt() == null
                ? LocalDateTime.of(1970, 1, 1, 0, 0) : user.getSuspendedAt();
        if (appealRepository.existsForUserSince(userId, since)) {
            throw new ConflictException("You have already appealed this suspension, and it was reviewed.");
        }
        try {
            Appeal appeal = appealRepository.saveAndFlush(Appeal.builder()
                    .user(user)
                    .reason(request.text().trim())
                    .suspensionReason(user.getSuspensionReason())
                    .status(AppealStatus.PENDING)
                    .build());
            return toResponse(appeal);
        } catch (DataIntegrityViolationException e) {
            // Two submits at once: the check above passed for both, and
            // uq_appeals_one_pending_per_user let only one through.
            throw new ConflictException("You already have an appeal waiting for review.");
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<AppealResponse> listForUser(Long userId) {
        return appealRepository.findByUserIdOrderBySubmittedAtDesc(userId).stream()
                .map(this::toResponse)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<AdminAppealResponse> listPending() {
        List<Appeal> pending = appealRepository.findPendingWithUser();
        if (pending.isEmpty()) return List.of();
        Map<Long, List<AppealResponse>> history = appealRepository
                .findDecidedByUserIds(pending.stream().map(a -> a.getUser().getId()).toList()).stream()
                .collect(Collectors.groupingBy(a -> a.getUser().getId(),
                        Collectors.mapping(this::toResponse, Collectors.toList())));
        return pending.stream().map(a -> {
            User u = a.getUser();
            return new AdminAppealResponse(
                    a.getId(), u.getId(), u.getFullName(), u.getEmail(), u.getRole().name(),
                    a.getReason(), a.getSuspensionReason(),
                    u.getSuspendedAt() == null ? null : u.getSuspendedAt().toString(),
                    u.getSuspendedUntil() == null ? null : u.getSuspendedUntil().toString(),
                    Boolean.TRUE.equals(u.getAutoSuspended()),
                    a.getStatus().name(),
                    a.getSubmittedAt() == null ? null : a.getSubmittedAt().toString(),
                    history.getOrDefault(u.getId(), List.of()));
        }).toList();
    }

    @Override
    @Transactional
    public AppealResponse respond(Long appealId, RespondAppealRequest request) {
        Appeal appeal = appealRepository.findById(appealId)
                .orElseThrow(() -> new ResourceNotFoundException("Appeal not found: " + appealId));
        AppealStatus decision = parseDecision(request.decision());
        String notes = request.adminNotes() == null || request.adminNotes().isBlank()
                ? null : request.adminNotes().trim();
        if (decision == AppealStatus.REJECTED && notes == null) {
            throw new BadRequestException("Say why the appeal is rejected — the account reads this.");
        }
        // One-shot: approving reinstates and rejecting notifies, and neither
        // should happen twice for one appeal.
        if (appeal.getStatus() != AppealStatus.PENDING) {
            throw new ConflictException("This appeal has already been decided.");
        }
        User user = appeal.getUser();
        if (user.getStatus() != UserStatus.SUSPENDED) {
            throw new ConflictException("This account is no longer suspended.");
        }

        appeal.setStatus(decision);
        appeal.setAdminNotes(notes);
        appeal.setRespondedAt(LocalDateTime.now());
        Appeal saved = appealRepository.saveAndFlush(appeal);

        if (decision == AppealStatus.APPROVED) {
            // The existing reinstatement path — clears the suspension and runs
            // everything reinstating restores (SuspensionCascadeService.onReinstated).
            userService.setUserStatus(user.getId(), "ACTIVE");
            notificationService.notify(user.getId(),
                    "Your account is active again",
                    "An admin reviewed your appeal and lifted your suspension."
                            + (notes == null ? "" : " " + notes),
                    "account.appealApproved",
                    Map.of("notes", notes == null ? "" : notes));
        } else {
            notificationService.notify(user.getId(),
                    "Your appeal was rejected",
                    "An admin reviewed your appeal and kept your suspension: " + notes,
                    "account.appealRejected",
                    Map.of("notes", notes));
        }
        return toResponse(saved);
    }

    private static AppealStatus parseDecision(String decision) {
        if ("APPROVED".equalsIgnoreCase(decision)) return AppealStatus.APPROVED;
        if ("REJECTED".equalsIgnoreCase(decision)) return AppealStatus.REJECTED;
        throw new BadRequestException("Decide APPROVED or REJECTED.");
    }

    private AppealResponse toResponse(Appeal a) {
        return new AppealResponse(
                a.getId(),
                a.getReason(),
                a.getSuspensionReason(),
                a.getStatus().name(),
                a.getAdminNotes(),
                a.getSubmittedAt() == null ? null : a.getSubmittedAt().toString(),
                a.getRespondedAt() == null ? null : a.getRespondedAt().toString()
        );
    }
}
