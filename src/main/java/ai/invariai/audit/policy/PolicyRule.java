package ai.invariai.audit.policy;

public record PolicyRule(
        String id,
        String category,
        String severity,
        String targetSpeaker,
        String pattern,
        String description) {
}
