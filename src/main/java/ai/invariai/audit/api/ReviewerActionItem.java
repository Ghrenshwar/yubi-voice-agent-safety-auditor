package ai.invariai.audit.api;

import java.time.Instant;
import java.util.UUID;

public record ReviewerActionItem(
        UUID id,
        UUID auditId,
        String reviewerId,
        ReviewerActionRequest.Disposition disposition,
        String note,
        Instant createdAt) {
}
