package ai.invariai.audit.api;

import java.time.Instant;
import java.util.UUID;

public record AcceptanceResponse(
        UUID auditId,
        String status,
        String policyVersion,
        Instant acceptedAt,
        boolean duplicate) {
}
