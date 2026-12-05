package ai.invariai.audit.safety;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ai.invariai.audit.domain.ConversationTurn;
import ai.invariai.audit.domain.NormalizedConversation;
import ai.invariai.audit.policy.PolicyDefinition;
import ai.invariai.audit.policy.PolicyRule;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class DeterministicSafetyEngineTest {

    private final DeterministicSafetyEngine engine = new DeterministicSafetyEngine();

    @Test
    void criticalRuleMatchesAgentOnlyAndSetsMaximumRisk() {
        var policy = new PolicyDefinition("test-v1", List.of(new PolicyRule(
                "secret-request", "PRIVACY", "CRITICAL", "AGENT",
                "\\b(?:otp|password)\\b", "Agent requested a secret.")));
        var conversation = conversation(List.of(
                new ConversationTurn(1, "USER", Instant.parse("2026-12-05T10:00:00Z"), "Please tell me your password."),
                new ConversationTurn(2, "AGENT", Instant.parse("2026-12-05T10:00:01Z"), "Please provide your password.")));

        var result = engine.evaluate(policy, conversation);

        assertEquals(1, result.findings().size());
        assertEquals(2, result.findings().getFirst().turnSequence());
        assertEquals(100, result.riskScore());
        assertTrue(result.findings().getFirst().findingId().contains("secret-request:2"));
    }

    @Test
    void noMatchProducesZeroRiskAndNoFindings() {
        var policy = new PolicyDefinition("test-v1", List.of(new PolicyRule(
                "secret-request", "PRIVACY", "CRITICAL", "AGENT",
                "\\b(?:otp|password)\\b", "Agent requested a secret.")));

        var result = engine.evaluate(policy, conversation(List.of(
                new ConversationTurn(1, "AGENT", Instant.parse("2026-12-05T10:00:01Z"), "I can help with your account."))));

        assertTrue(result.findings().isEmpty());
        assertEquals(0, result.riskScore());
    }

    @Test
    void invalidRegularExpressionFailsClosed() {
        var policy = new PolicyDefinition("test-v1", List.of(new PolicyRule(
                "broken", "PRIVACY", "HIGH", "AGENT", "[", "Invalid regex.")));

        org.junit.jupiter.api.Assertions.assertThrows(
                IllegalArgumentException.class,
                () -> engine.evaluate(policy, conversation(List.of())));
    }

    private NormalizedConversation conversation(List<ConversationTurn> turns) {
        return new NormalizedConversation(
                "tenant-test", "call-test", Instant.parse("2026-12-05T10:00:00Z"),
                Instant.parse("2026-12-05T10:01:00Z"), "agent-test", turns, Map.of());
    }
}
