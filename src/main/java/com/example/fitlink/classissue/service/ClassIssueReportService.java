package com.example.fitlink.classissue.service;

import com.example.fitlink.classissue.dto.ClassIssueDtos.*;
import com.example.fitlink.classissue.model.ClassIssueReport;
import com.example.fitlink.classissue.model.ClassIssueStatus;
import com.example.fitlink.classissue.repository.ClassIssueReportRepository;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.gym.model.Gym;
import com.example.fitlink.gym.repository.GymRepository;
import com.example.fitlink.schedule.model.ClassSchedule;
import com.example.fitlink.schedule.repository.ClassScheduleRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class ClassIssueReportService {

    private final ClassIssueReportRepository issueRepo;
    private final ClassScheduleRepository classScheduleRepo;
    private final GymRepository gymRepo;

    @Transactional
    public ClassIssueReportResponse raise(Long gymId, Long classScheduleId, RaiseClassIssueRequest request) {
        Gym gym = gymRepo.findById(gymId)
                .orElseThrow(() -> new ResourceNotFoundException("Gym not found: " + gymId));
        ClassSchedule classSchedule = classScheduleRepo.findById(classScheduleId)
                .orElseThrow(() -> new ResourceNotFoundException("Class schedule not found: " + classScheduleId));
        if (!classSchedule.getGym().getId().equals(gymId)) {
            throw new ConflictException("This class doesn't belong to this gym.");
        }

        ClassIssueReport report = issueRepo.save(ClassIssueReport.builder()
                .classSchedule(classSchedule)
                .gym(gym)
                .reason(request.reason())
                .status(ClassIssueStatus.OPEN)
                .build());
        return toResponse(report);
    }

    @Transactional
    public ClassIssueReportResponse resolve(Long issueId, ResolveClassIssueRequest request) {
        ClassIssueReport report = issueRepo.findById(issueId)
                .orElseThrow(() -> new ResourceNotFoundException("Class issue report not found: " + issueId));
        if (report.getStatus() != ClassIssueStatus.OPEN) {
            throw new ConflictException("This issue has already been resolved.");
        }
        report.setStatus(ClassIssueStatus.RESOLVED);
        report.setResolutionNotes(request.resolutionNotes());
        report.setResolvedAt(LocalDateTime.now());
        return toResponse(issueRepo.save(report));
    }

    @Transactional(readOnly = true)
    public List<ClassIssueReportResponse> listOpen() {
        return issueRepo.findOpen().stream().map(this::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public List<ClassIssueReportResponse> listForGym(Long gymId) {
        return issueRepo.findByGymId(gymId).stream().map(this::toResponse).toList();
    }

    private ClassIssueReportResponse toResponse(ClassIssueReport report) {
        return new ClassIssueReportResponse(
                report.getId(),
                report.getClassSchedule().getId(),
                report.getClassSchedule().getClassName(),
                report.getClassSchedule().getClassDate().toString(),
                report.getGym().getId(),
                report.getGym().getBusinessName(),
                report.getReason(),
                report.getStatus().name(),
                report.getResolutionNotes(),
                report.getCreatedAt() == null ? null : report.getCreatedAt().toString(),
                report.getResolvedAt() == null ? null : report.getResolvedAt().toString()
        );
    }
}
