package ai.invariai.audit.api;

import java.time.Instant;
import java.util.UUID;
import ai.invariai.audit.safety.EvaluationResult;

public record AuditStatusResponse(
        UUID auditId,
        String conversationId,
        String status,
        String policyVersion,
        Instant acceptedAt,
        int attemptCount,
        Integer riskScore,
        EvaluationResult result) {
}
