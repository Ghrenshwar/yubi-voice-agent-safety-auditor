package ai.invariai.audit.api;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ReviewerActionRequest(
        @NotNull Disposition disposition,
        @Size(max = 1000) String note) {

    public enum Disposition {
        CONFIRMED_VIOLATION,
        FALSE_POSITIVE,
        ESCALATED,
        FOLLOW_UP
    }
}
