package ai.invariai.audit.domain;

import java.time.Instant;
import java.util.List;
import java.util.Map;

public record NormalizedConversation(
        String tenantId,
        String conversationId,
        Instant startedAt,
        Instant endedAt,
        String agentId,
        List<ConversationTurn> turns,
        Map<String, String> metadata) {
}
