package ai.invariai.audit.application;

import java.time.Instant;
import java.util.UUID;

public record AcceptedAudit(UUID auditId, String status, String policyVersion, Instant acceptedAt, boolean duplicate) {
}
