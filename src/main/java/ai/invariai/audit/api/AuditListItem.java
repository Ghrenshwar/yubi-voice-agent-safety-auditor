package ai.invariai.audit.api;

import java.time.Instant;
import java.util.UUID;

public record AuditListItem(
        UUID auditId,
        String conversationId,
        String status,
        String policyVersion,
        Instant acceptedAt,
        int attemptCount,
        Integer riskScore) {
}
