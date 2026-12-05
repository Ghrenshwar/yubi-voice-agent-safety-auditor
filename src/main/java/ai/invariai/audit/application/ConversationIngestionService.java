package ai.invariai.audit.application;

import ai.invariai.audit.api.ConversationIngestRequest;
import ai.invariai.audit.api.IdempotencyConflictException;
import ai.invariai.audit.api.InvalidConversationException;
import ai.invariai.audit.domain.ConversationTurn;
import ai.invariai.audit.domain.NormalizedConversation;
import ai.invariai.audit.persistence.AuditLookup;
import ai.invariai.audit.persistence.AuditWriter;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

@Service
public class ConversationIngestionService {

    private final JsonMapper objectMapper;
    private final AuditWriter auditWriter;
    private final AuditLookup auditLookup;

    public ConversationIngestionService(
            JsonMapper objectMapper,
            AuditWriter auditWriter,
            AuditLookup auditLookup) {
        this.objectMapper = objectMapper;
        this.auditWriter = auditWriter;
        this.auditLookup = auditLookup;
    }

    public AcceptedAudit accept(ConversationIngestRequest request) {
        validateConversation(request);
        String canonicalPayload = canonicalPayload(request);
        String payloadHash = sha256(canonicalPayload);
        UUID auditId = UUID.randomUUID();
        Instant acceptedAt = Instant.now();

        try {
            return auditWriter.insertAccepted(
                    auditId, request, canonicalPayload, payloadHash, acceptedAt);
        } catch (DuplicateKeyException duplicate) {
            AuditLookup.ExistingAudit existing = auditLookup.findByIdempotencyKey(
                    request.tenantId(), request.idempotencyKey())
                    .orElseThrow(() -> duplicate);
            if (!existing.payloadHash().equals(payloadHash)) {
                throw new IdempotencyConflictException();
            }
            return new AcceptedAudit(
                    existing.auditId(), existing.status(), existing.policyVersion(),
                    existing.acceptedAt(), true);
        }
    }

    private void validateConversation(ConversationIngestRequest request) {
        if (!request.endedAt().isAfter(request.startedAt())) {
            throw new InvalidConversationException("endedAt must be after startedAt.");
        }
        List<ConversationIngestRequest.TurnRequest> turns = request.turns();
        var ordered = turns.stream()
                .sorted(Comparator.comparing(ConversationIngestRequest.TurnRequest::sequence))
                .toList();
        int previousSequence = 0;
        Instant previousTimestamp = null;
        for (var turn : ordered) {
            if (turn.sequence() <= previousSequence) {
                throw new InvalidConversationException("Turn sequence numbers must be unique and positive.");
            }
            if (turn.timestamp().isBefore(request.startedAt()) || turn.timestamp().isAfter(request.endedAt())) {
                throw new InvalidConversationException("Turn timestamps must fall within the conversation interval.");
            }
            if (previousTimestamp != null && turn.timestamp().isBefore(previousTimestamp)) {
                throw new InvalidConversationException("Turn timestamps must be nondecreasing by sequence.");
            }
            previousSequence = turn.sequence();
            previousTimestamp = turn.timestamp();
        }
    }

    private String canonicalPayload(ConversationIngestRequest request) {
        List<ConversationIngestRequest.TurnRequest> turns = request.turns().stream()
                .sorted(Comparator.comparing(ConversationIngestRequest.TurnRequest::sequence))
                .toList();
        Map<String, String> metadata = request.metadata() == null
                ? Map.of()
                : new TreeMap<String, String>(request.metadata());
        var normalizedTurns = turns.stream()
                .map(turn -> new ConversationTurn(
                        turn.sequence(), turn.speaker().name(), turn.timestamp(), turn.text()))
                .toList();
        NormalizedConversation canonical = new NormalizedConversation(
                request.tenantId(), request.conversationId(), request.startedAt(), request.endedAt(),
                request.agentId(), normalizedTurns, metadata);
        try {
            return objectMapper.writeValueAsString(canonical);
        } catch (JacksonException exception) {
            throw new IllegalStateException("Could not serialize validated conversation.", exception);
        }
    }

    private String sha256(String payload) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(payload.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available.", exception);
        }
    }
}
