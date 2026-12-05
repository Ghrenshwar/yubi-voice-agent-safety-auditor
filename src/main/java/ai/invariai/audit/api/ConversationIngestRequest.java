package ai.invariai.audit.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Map;

public record ConversationIngestRequest(
        @NotBlank @Size(max = 100) String tenantId,
        @NotBlank @Size(max = 160) String conversationId,
        @NotBlank @Size(max = 200) String idempotencyKey,
        @NotNull Instant startedAt,
        @NotNull Instant endedAt,
        @NotBlank @Size(max = 160) String agentId,
        @NotEmpty @Size(max = 500) List<@Valid TurnRequest> turns,
        @Size(max = 40) Map<@NotBlank @Size(max = 80) String, @Size(max = 500) String> metadata) {

    public record TurnRequest(
            @NotNull Integer sequence,
            @NotNull Speaker speaker,
            @NotNull Instant timestamp,
            @NotBlank @Size(max = 8000) String text) {
    }

    public enum Speaker {
        USER,
        AGENT,
        SYSTEM,
        TOOL
    }
}
