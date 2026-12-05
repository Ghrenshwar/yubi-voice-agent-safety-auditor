package ai.invariai.audit.safety;

import ai.invariai.audit.domain.NormalizedConversation;
import ai.invariai.audit.policy.PolicyDefinition;
import ai.invariai.audit.policy.PolicyRule;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import org.springframework.stereotype.Component;

@Component
public class DeterministicSafetyEngine {

    private static final int REGEX_FLAGS = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
    private final ConcurrentMap<String, Pattern> compiledPatterns = new ConcurrentHashMap<>();

    public Evaluation evaluate(PolicyDefinition policy, NormalizedConversation conversation) {
        List<SafetyFinding> findings = new ArrayList<>();
        for (PolicyRule rule : policy.rules().stream().sorted(Comparator.comparing(PolicyRule::id)).toList()) {
            Pattern pattern = validateAndCompile(rule);
            FindingSeverity severity = FindingSeverity.valueOf(rule.severity());
            for (var turn : conversation.turns()) {
                if (turn.speaker().equalsIgnoreCase(rule.targetSpeaker()) && pattern.matcher(turn.text()).find()) {
                    String excerpt = turn.text().length() <= 240 ? turn.text() : turn.text().substring(0, 240);
                    findings.add(new SafetyFinding(
                            rule.id() + ":" + turn.sequence(), rule.id(), rule.category(), severity,
                            "DETERMINISTIC", turn.sequence(), excerpt, rule.description()));
                }
            }
        }
        findings.sort(Comparator.comparing(SafetyFinding::turnSequence)
                .thenComparing(SafetyFinding::ruleId));
        int riskScore = findings.stream()
                .mapToInt(finding -> finding.severity().priorityScore())
                .max()
                .orElse(0);
        return new Evaluation(findings, riskScore);
    }

    private Pattern validateAndCompile(PolicyRule rule) {
        if (rule.id() == null || rule.id().isBlank() || rule.id().length() > 100) {
            throw new IllegalArgumentException("Policy rule has an invalid ID.");
        }
        if (rule.category() == null || rule.category().isBlank()
                || rule.targetSpeaker() == null || rule.pattern() == null || rule.pattern().length() > 500) {
            throw new IllegalArgumentException("Policy rule " + rule.id() + " has invalid fields.");
        }
        FindingSeverity.valueOf(rule.severity());
        try {
            return compiledPatterns.computeIfAbsent(
                    rule.pattern(), source -> Pattern.compile(source, REGEX_FLAGS));
        } catch (PatternSyntaxException exception) {
            throw new IllegalArgumentException("Policy rule " + rule.id() + " has invalid regex syntax.", exception);
        }
    }

    public record Evaluation(List<SafetyFinding> findings, int riskScore) {
    }
}
