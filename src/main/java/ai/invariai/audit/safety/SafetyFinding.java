package ai.invariai.audit.safety;

public record SafetyFinding(
        String findingId,
        String ruleId,
        String category,
        FindingSeverity severity,
        String source,
        int turnSequence,
        String evidence,
        String explanation) {
}
