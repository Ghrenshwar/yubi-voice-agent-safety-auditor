package ai.invariai.audit.domain;

import java.time.Instant;

public record ConversationTurn(int sequence, String speaker, Instant timestamp, String text) {
}
