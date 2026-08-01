package com.example.fitlink.classissue.dto;

public final class ClassIssueDtos {
    private ClassIssueDtos() {}

    public record RaiseClassIssueRequest(String reason) {}

    public record ResolveClassIssueRequest(String resolutionNotes) {}

    public record ClassIssueReportResponse(
            Long id,
            Long classScheduleId,
            String className,
            String classDate,
            Long gymId,
            String gymName,
            String reason,
            String status,
            String resolutionNotes,
            String createdAt,
            String resolvedAt
    ) {}
}
