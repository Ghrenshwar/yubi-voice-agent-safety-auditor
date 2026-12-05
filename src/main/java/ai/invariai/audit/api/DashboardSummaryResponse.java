package ai.invariai.audit.api;

public record DashboardSummaryResponse(
        long totalAudits,
        long acceptedLast24Hours,
        long critical,
        long high,
        long medium,
        long low,
        long pending,
        long leased,
        long failed,
        long oldestBacklogAgeMillis) {
}
