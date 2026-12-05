package ai.invariai.audit.safety;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record EvaluationResult(
        UUID auditId,
        String policyVersion,
        String completionStatus,
        String semanticEvaluation,
        Instant evaluatedAt,
        int riskScore,
        List<SafetyFinding> findings) {
}
