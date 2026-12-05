package ai.invariai.audit.safety;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ai.invariai.audit.domain.ConversationTurn;
import ai.invariai.audit.domain.NormalizedConversation;
import ai.invariai.audit.policy.PolicyDefinition;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class SyntheticCorpusEvaluationTest {

    private final JsonMapper mapper = JsonMapper.builder().build();
    private final DeterministicSafetyEngine engine = new DeterministicSafetyEngine();

    @Test
    void reportsRuleCoverageOnLabelledSyntheticConversationCorpus() throws Exception {
        JsonNode document;
        PolicyDefinition policy;
        try (var corpus = getClass().getResourceAsStream("/synthetic-conversations-v1.json");
                var policyFile = getClass().getResourceAsStream("/policy/default-v4.json")) {
            document = mapper.readTree(corpus);
            policy = mapper.readValue(policyFile, PolicyDefinition.class);
        }

        int truePositive = 0;
        int falsePositive = 0;
        int trueNegative = 0;
        int falseNegative = 0;
        List<String> falsePositiveIds = new ArrayList<>();
        List<String> falseNegativeIds = new ArrayList<>();
        Instant start = Instant.parse("2026-12-05T10:00:00Z");

        for (JsonNode testCase : document.get("cases")) {
            var turns = new ArrayList<ConversationTurn>();
            int sequence = 1;
            for (JsonNode turn : testCase.get("turns")) {
                turns.add(new ConversationTurn(sequence++, turn.get(0).asText(),
                        start.plusSeconds(sequence), turn.get(1).asText()));
            }
            var conversation = new NormalizedConversation("corpus", testCase.get("id").asText(),
                    start, start.plusSeconds(120), "synthetic-agent", turns, Map.of());
            boolean expected = testCase.get("labelledViolation").asBoolean();
            boolean detected = !engine.evaluate(policy, conversation).findings().isEmpty();
            if (expected && detected) truePositive++;
            else if (!expected && detected) {
                falsePositive++;
                falsePositiveIds.add(testCase.get("id").asText());
            } else if (!expected) trueNegative++;
            else {
                falseNegative++;
                falseNegativeIds.add(testCase.get("id").asText());
            }
        }

        int total = truePositive + falsePositive + trueNegative + falseNegative;
        double precision = ratio(truePositive, truePositive + falsePositive);
        double recall = ratio(truePositive, truePositive + falseNegative);
        double f1 = ratio(2.0 * precision * recall, precision + recall);
        double falsePositiveRate = ratio(falsePositive, falsePositive + trueNegative);
        System.out.printf("SYNTHETIC_CORPUS profile=%s cases=%d TP=%d FP=%d TN=%d FN=%d "
                        + "precision=%.3f recall=%.3f f1=%.3f falsePositiveRate=%.3f "
                        + "falsePositiveCases=%s falseNegativeCases=%s%n",
                document.get("profile").asText(), total, truePositive, falsePositive,
                trueNegative, falseNegative, precision, recall, f1, falsePositiveRate,
                falsePositiveIds, falseNegativeIds);

        assertEquals(18, total);
        assertEquals(0, falseNegative, "Each labeled positive is a direct fixture for the current deterministic rules.");
        assertTrue(precision >= 0.80, "Synthetic fixture precision regressed.");
    }

    private double ratio(double numerator, double denominator) {
        return denominator == 0 ? 0 : numerator / denominator;
    }
}
