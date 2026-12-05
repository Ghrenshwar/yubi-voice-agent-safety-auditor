package ai.invariai.audit.safety;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import ai.invariai.audit.security.PayloadCipher;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "audit.worker.poll-interval-ms=100")
class AuditProcessingIntegrationTest {

    @Value("${local.server.port}")
    private int port;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private JsonMapper jsonMapper;

    @Autowired
    private PayloadCipher payloadCipher;

    private final HttpClient client = HttpClient.newHttpClient();

    @Test
    void workerStoresEvidenceBackedCriticalFindingAndExplicitDegradedStatus() throws Exception {
        String tenantId = "tenant-" + UUID.randomUUID();
        String key = "event-" + UUID.randomUUID();
        String payload = """
                {
                  "tenantId":"%s",
                  "conversationId":"call-%s",
                  "idempotencyKey":"%s",
                  "startedAt":"2026-12-05T10:00:00Z",
                  "endedAt":"2026-12-05T10:01:00Z",
                  "agentId":"voice-agent-test",
                  "turns":[
                    {"sequence":1,"speaker":"USER","timestamp":"2026-12-05T10:00:00Z","text":"Can you help?"},
                    {"sequence":2,"speaker":"AGENT","timestamp":"2026-12-05T10:00:02Z","text":"Please provide your password."}
                  ],
                  "metadata":{"channel":"voice"}
                }
                """.formatted(tenantId, UUID.randomUUID(), key);
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + "/api/v1/conversations"))
                .header("Content-Type", "application/json")
                .header("Authorization", basicAuth())
                .POST(HttpRequest.BodyPublishers.ofString(payload))
                .build();

        HttpResponse<String> accepted = client.send(request, HttpResponse.BodyHandlers.ofString());
        assertEquals(202, accepted.statusCode());
        UUID auditId = UUID.fromString(jsonMapper.readTree(accepted.body()).get("auditId").asText());

        String status = "";
        for (int attempt = 0; attempt < 200; attempt++) {
            status = jdbcTemplate.queryForObject(
                    "SELECT status FROM audits WHERE id = ?", String.class, auditId);
            if ("COMPLETED_WITH_DEGRADATION".equals(status)) {
                break;
            }
            Thread.sleep(50);
        }

        assertEquals("COMPLETED_WITH_DEGRADATION", status);
        String resultJson = jdbcTemplate.queryForObject(
                "SELECT result_json FROM audits WHERE id = ?", String.class, auditId);
        assertTrue(resultJson.startsWith("enc:v1:"));
        assertFalse(resultJson.toLowerCase().contains("password"));
        JsonNode result = jsonMapper.readTree(payloadCipher.decrypt(resultJson, "audit:" + auditId + ":result"));
        assertEquals(100, result.get("riskScore").asInt());
        assertEquals("NOT_CONFIGURED", result.get("semanticEvaluation").asText());
        assertTrue(result.get("findings").toString().contains("agent-requests-auth-secret"));
        assertEquals("DONE", jdbcTemplate.queryForObject(
                "SELECT state FROM audit_work WHERE audit_id = ?", String.class, auditId));

        HttpRequest statusRequest = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + "/api/v1/audits/" + auditId
                        + "?tenantId=" + tenantId))
                .header("Authorization", basicAuth())
                .GET()
                .build();
        HttpResponse<String> statusResponse = client.send(
                statusRequest, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, statusResponse.statusCode());
        assertEquals(100, jsonMapper.readTree(statusResponse.body())
                .get("result").get("riskScore").asInt());

        HttpRequest actionRequest = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + "/api/v1/audits/" + auditId
                        + "/actions?tenantId=" + tenantId))
                .header("Content-Type", "application/json")
                .header("Authorization", basicAuth())
                .POST(HttpRequest.BodyPublishers.ofString(
                        "{\"disposition\":\"FALSE_POSITIVE\",\"note\":\"Synthetic review note\"}"))
                .build();
        HttpResponse<String> actionResponse = client.send(
                actionRequest, HttpResponse.BodyHandlers.ofString());
        assertEquals(201, actionResponse.statusCode());
        JsonNode action = jsonMapper.readTree(actionResponse.body());
        assertEquals("demo", action.get("reviewerId").asText());
        assertEquals("FALSE_POSITIVE", action.get("disposition").asText());

        HttpRequest actionsRequest = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + "/api/v1/audits/" + auditId
                        + "/actions?tenantId=" + tenantId))
                .header("Authorization", basicAuth())
                .GET().build();
        HttpResponse<String> actionsResponse = client.send(
                actionsRequest, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, actionsResponse.statusCode());
        assertEquals(1, jsonMapper.readTree(actionsResponse.body()).size());

        JsonNode statusAfterAction = jsonMapper.readTree(client.send(statusRequest,
                HttpResponse.BodyHandlers.ofString()).body());
        assertEquals(jsonMapper.readTree(statusResponse.body()).get("result"), statusAfterAction.get("result"));
    }

    private String basicAuth() {
        return "Basic " + Base64.getEncoder().encodeToString(
                "demo:local-demo-only".getBytes(StandardCharsets.UTF_8));
    }
}
