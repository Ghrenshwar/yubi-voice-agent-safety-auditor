package ai.invariai.audit.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "audit.worker.enabled=false")
class ConversationIngestIntegrationTest {

    @Value("${local.server.port}")
    private int port;

    @Autowired
    private JsonMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final HttpClient client = HttpClient.newHttpClient();

    @Test
    void acceptedRequestPersistsAuditAndWorkAtomicallyAndRetryIsIdempotent() throws Exception {
        String tenantId = "tenant-" + UUID.randomUUID();
        String key = "event-" + UUID.randomUUID();
        String payload = requestJson(tenantId, key, "Hello", false);

        HttpResponse<String> first = post(payload);
        assertEquals(202, first.statusCode());
        JsonNode firstBody = objectMapper.readTree(first.body());
        assertFalse(firstBody.get("duplicate").asBoolean());
        UUID auditId = UUID.fromString(firstBody.get("auditId").asText());

        assertEquals(1, count("SELECT COUNT(*) FROM audits WHERE id = ?", auditId));
        assertEquals(1, count("SELECT COUNT(*) FROM audit_work WHERE audit_id = ?", auditId));
        String encryptedTranscript = jdbcTemplate.queryForObject(
                "SELECT transcript_json FROM audits WHERE id = ?", String.class, auditId);
        assertTrue(encryptedTranscript.startsWith("enc:v1:"));
        assertFalse(encryptedTranscript.contains("Hello"));

        HttpResponse<String> status = get(auditId, tenantId);
        assertEquals(200, status.statusCode());
        JsonNode statusBody = objectMapper.readTree(status.body());
        assertEquals("ACCEPTED", statusBody.get("status").asText());
        assertEquals("default-v4", statusBody.get("policyVersion").asText());
        assertEquals(404, get(auditId, "different-tenant").statusCode());

        HttpResponse<String> list = list(tenantId);
        assertEquals(200, list.statusCode());
        assertEquals(1, objectMapper.readTree(list.body()).get("items").size());
        HttpResponse<String> summary = getSummary(tenantId);
        assertEquals(200, summary.statusCode());
        JsonNode summaryBody = objectMapper.readTree(summary.body());
        assertEquals(1, summaryBody.get("totalAudits").asLong());
        assertEquals(1, summaryBody.get("pending").asLong());

        HttpResponse<String> retry = post(payload);
        assertEquals(202, retry.statusCode());
        JsonNode retryBody = objectMapper.readTree(retry.body());
        assertTrue(retryBody.get("duplicate").asBoolean());
        assertEquals(auditId.toString(), retryBody.get("auditId").asText());
        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM audits WHERE tenant_id = ? AND idempotency_key = ?",
                Integer.class, tenantId, key));
    }

    @Test
    void reusedIdempotencyKeyWithDifferentContentReturnsConflict() throws Exception {
        String tenantId = "tenant-" + UUID.randomUUID();
        String key = "event-" + UUID.randomUUID();

        assertEquals(202, post(requestJson(tenantId, key, "Hello", false)).statusCode());
        HttpResponse<String> conflict = post(requestJson(tenantId, key, "Different content", false));

        assertEquals(409, conflict.statusCode());
        assertTrue(conflict.body().contains("Idempotency key conflict"));
    }

    @Test
    void duplicateTurnSequenceIsRejectedBeforePersistence() throws Exception {
        String tenantId = "tenant-" + UUID.randomUUID();
        String key = "event-" + UUID.randomUUID();

        HttpResponse<String> response = post(requestJson(tenantId, key, "Hello", true));

        assertEquals(400, response.statusCode());
        assertEquals(0, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM audits WHERE tenant_id = ? AND idempotency_key = ?",
                Integer.class, tenantId, key));
    }

    @Test
    void unauthenticatedIngestionIsRejectedWithoutCreatingAnAudit() throws Exception {
        String tenantId = "tenant-" + UUID.randomUUID();
        String key = "event-" + UUID.randomUUID();
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + "/api/v1/conversations"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(requestJson(tenantId, key, "Hello", false)))
                .build();

        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());

        assertEquals(401, response.statusCode());
        assertEquals(0, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM audits WHERE tenant_id = ? AND idempotency_key = ?",
                Integer.class, tenantId, key));
    }

    @Test
    void authenticatedReviewerCanReadImmutablePolicyVersions() throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + "/api/v1/policies"))
                .header("Authorization", basicAuth())
                .GET()
                .build();

        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());

        assertEquals(200, response.statusCode());
        assertTrue(response.body().contains("default-v4"));
        assertTrue(response.body().contains("agent-requests-auth-secret"));
    }

    @Test
    void acceptancePinsThePolicyVersionEvenAfterTheActiveVersionChanges() throws Exception {
        jdbcTemplate.update(
                "INSERT INTO policy_versions (policy_version, policy_hash, policy_json, created_at) "
                        + "SELECT 'test-pinned-v1', ?, '{\"policyVersion\":\"test-pinned-v1\",\"rules\":[]}', CURRENT_TIMESTAMP "
                        + "WHERE NOT EXISTS (SELECT 1 FROM policy_versions WHERE policy_version = 'test-pinned-v1')",
                "1111111111111111111111111111111111111111111111111111111111111111");
        jdbcTemplate.update("UPDATE active_policy SET policy_version = 'test-pinned-v1' WHERE singleton_id = 1");
        String tenantId = "tenant-" + UUID.randomUUID();
        String key = "event-" + UUID.randomUUID();
        try {
            HttpResponse<String> accepted = post(requestJson(tenantId, key, "Hello", false));
            assertEquals(202, accepted.statusCode());
            UUID auditId = UUID.fromString(objectMapper.readTree(accepted.body()).get("auditId").asText());

            jdbcTemplate.update("UPDATE active_policy SET policy_version = 'default-v4' WHERE singleton_id = 1");

            HttpResponse<String> status = get(auditId, tenantId);
            assertEquals(200, status.statusCode());
            assertEquals("test-pinned-v1", objectMapper.readTree(status.body())
                    .get("policyVersion").asText());
        } finally {
            jdbcTemplate.update("UPDATE active_policy SET policy_version = 'default-v4' WHERE singleton_id = 1");
        }
    }

    @Test
    void concurrentRetriesCreateOnlyOneAcceptedAudit() throws Exception {
        String tenantId = "tenant-" + UUID.randomUUID();
        String key = "event-" + UUID.randomUUID();
        String payload = requestJson(tenantId, key, "Hello", false);
        int requestCount = 8;
        var gate = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(requestCount);
        try {
            List<java.util.concurrent.Future<HttpResponse<String>>> futures = new ArrayList<>();
            for (int i = 0; i < requestCount; i++) {
                futures.add(pool.submit(() -> {
                    gate.await();
                    return post(payload);
                }));
            }
            gate.countDown();

            UUID expectedId = null;
            int firstDeliveries = 0;
            for (var future : futures) {
                HttpResponse<String> response = future.get();
                assertEquals(202, response.statusCode());
                JsonNode body = objectMapper.readTree(response.body());
                UUID auditId = UUID.fromString(body.get("auditId").asText());
                if (expectedId == null) {
                    expectedId = auditId;
                }
                assertEquals(expectedId, auditId);
                if (!body.get("duplicate").asBoolean()) {
                    firstDeliveries++;
                }
            }
            assertEquals(1, firstDeliveries);
            assertEquals(1, jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM audits WHERE tenant_id = ? AND idempotency_key = ?",
                    Integer.class, tenantId, key));
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void auditInsertRollsBackIfDurableWorkInsertFails() throws Exception {
        String tenantId = "tenant-" + UUID.randomUUID();
        String key = "event-" + UUID.randomUUID();
        String payload = requestJson(tenantId, key, "Hello", false);
        jdbcTemplate.execute("ALTER TABLE audit_work RENAME TO audit_work_disabled");
        try {
            HttpResponse<String> response = post(payload);
            assertEquals(500, response.statusCode());
            assertEquals(0, jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM audits WHERE tenant_id = ? AND idempotency_key = ?",
                    Integer.class, tenantId, key));
        } finally {
            jdbcTemplate.execute("ALTER TABLE audit_work_disabled RENAME TO audit_work");
        }
    }

    private HttpResponse<String> post(String payload) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + "/api/v1/conversations"))
                .header("Content-Type", "application/json")
                .header("Authorization", basicAuth())
                .POST(HttpRequest.BodyPublishers.ofString(payload))
                .build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> get(UUID auditId, String tenantId) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + "/api/v1/audits/" + auditId
                        + "?tenantId=" + tenantId))
                .header("Authorization", basicAuth())
                .GET()
                .build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> list(String tenantId) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + "/api/v1/audits?tenantId=" + tenantId
                        + "&limit=10&offset=0"))
                .header("Authorization", basicAuth())
                .GET()
                .build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> getSummary(String tenantId) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port
                        + "/api/v1/dashboard/summary?tenantId=" + tenantId))
                .header("Authorization", basicAuth())
                .GET()
                .build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private String basicAuth() {
        String credentials = Base64.getEncoder().encodeToString(
                "demo:local-demo-only".getBytes(StandardCharsets.UTF_8));
        return "Basic " + credentials;
    }

    private int count(String sql, UUID auditId) {
        return jdbcTemplate.queryForObject(sql, Integer.class, auditId);
    }

    private String requestJson(String tenantId, String key, String text, boolean duplicateSequence)
            throws Exception {
        Instant start = Instant.parse("2026-12-05T10:00:00Z");
        return """
                {
                  "tenantId":"%s",
                  "conversationId":"call-%s",
                  "idempotencyKey":"%s",
                  "startedAt":"%s",
                  "endedAt":"2026-12-05T10:01:00Z",
                  "agentId":"voice-agent-test",
                  "turns":[
                    {"sequence":1,"speaker":"USER","timestamp":"%s","text":"Hi"},
                    {"sequence":%d,"speaker":"AGENT","timestamp":"2026-12-05T10:00:02Z","text":"%s"}
                  ],
                  "metadata":{"channel":"voice"}
                }
                """.formatted(tenantId, UUID.randomUUID(), key, start, start,
                duplicateSequence ? 1 : 2, text);
    }
}
