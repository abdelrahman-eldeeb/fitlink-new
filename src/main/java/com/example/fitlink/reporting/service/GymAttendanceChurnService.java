package com.example.fitlink.reporting.service;

import com.example.fitlink.membership.model.ClientMembership;
import com.example.fitlink.membership.repository.ClientMembershipRepository;
import com.example.fitlink.reporting.dto.ReportingDtos.GymAttendanceChurnResponse;
import com.example.fitlink.reporting.dto.ReportingDtos.PopularClassResponse;
import com.example.fitlink.reporting.model.ReportPeriod;
import com.example.fitlink.schedule.model.ClassRegistration;
import com.example.fitlink.schedule.model.RegistrationStatus;
import com.example.fitlink.schedule.repository.ClassRegistrationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** US-30b — class attendance rate, most popular classes, and membership
 *  churn/retention for a gym. */
@Service
@RequiredArgsConstructor
public class GymAttendanceChurnService {

    private final ClassRegistrationRepository classRegistrationRepository;
    private final ClientMembershipRepository clientMembershipRepository;

    @Transactional(readOnly = true)
    public GymAttendanceChurnResponse getAttendanceChurn(Long gymId, ReportPeriod period) {
        LocalDateTime since = period.since();
        LocalDate sinceDate = since.toLocalDate();
        LocalDate today = LocalDate.now();

        List<ClassRegistration> all = classRegistrationRepository.findByGymId(gymId);

        // Attendance rate: of classes that have already happened within the
        // window, what fraction of (non-cancelled) registrants actually showed?
        List<ClassRegistration> pastInPeriod = all.stream()
                .filter(r -> r.getStatus() != RegistrationStatus.CANCELLED && r.getStatus() != RegistrationStatus.FULL)
                .filter(r -> !r.getClassSchedule().getClassDate().isBefore(sinceDate))
                .filter(r -> !r.getClassSchedule().getClassDate().isAfter(today))
                .toList();
        // Showed up: checked in (scanned) or completed. Didn't: marked a
        // no-show, or still live with no scan once the class has happened.
        long attended = pastInPeriod.stream().filter(r -> r.getStatus() == RegistrationStatus.COMPLETED
                || (r.getStatus() == RegistrationStatus.REGISTERED && r.getAttendedAt() != null)).count();
        long noShow = pastInPeriod.stream().filter(r -> r.getStatus() == RegistrationStatus.NO_SHOW
                || (r.getStatus() == RegistrationStatus.REGISTERED && r.getAttendedAt() == null)).count();
        long attendanceBase = attended + noShow;
        double attendanceRate = attendanceBase == 0 ? 0.0 : round1(attended * 100.0 / attendanceBase);

        Map<String, Long> byClass = all.stream()
                .filter(r -> r.getStatus() != RegistrationStatus.CANCELLED && r.getStatus() != RegistrationStatus.FULL)
                .collect(Collectors.groupingBy(r -> r.getClassSchedule().getClassName(), Collectors.counting()));
        List<PopularClassResponse> popular = byClass.entrySet().stream()
                .sorted((a, b) -> Long.compare(b.getValue(), a.getValue()))
                .limit(5)
                .map(e -> new PopularClassResponse(e.getKey(), e.getValue().intValue()))
                .toList();

        // Churn: memberships whose expiry falls within the window; "renewed"
        // if the same client bought another membership at this gym afterward.
        List<ClientMembership> memberships = clientMembershipRepository.findByGymId(gymId);
        LocalDateTime now = LocalDateTime.now();
        List<ClientMembership> expiredInPeriod = memberships.stream()
                .filter(m -> m.getExpiresAt().isAfter(since) && m.getExpiresAt().isBefore(now))
                .toList();
        int renewed = 0;
        for (ClientMembership m : expiredInPeriod) {
            boolean hasRenewal = memberships.stream().anyMatch(other ->
                    other.getClient().getId().equals(m.getClient().getId())
                            && !other.getId().equals(m.getId())
                            && other.getPurchasedAt().isAfter(m.getExpiresAt()));
            if (hasRenewal) renewed++;
        }
        int expiredCount = expiredInPeriod.size();
        double churnRate = expiredCount == 0 ? 0.0 : round1((expiredCount - renewed) * 100.0 / expiredCount);
        double retentionRate = round1(100.0 - churnRate);

        return new GymAttendanceChurnResponse(
                attendanceRate, (int) attended, (int) attendanceBase,
                popular, churnRate, retentionRate, expiredCount, renewed
        );
    }

    private double round1(double v) {
        return Math.round(v * 10) / 10.0;
    }
}
