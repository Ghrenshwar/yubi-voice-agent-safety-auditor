package ai.invariai.audit.api;

import ai.invariai.audit.application.AcceptedAudit;
import ai.invariai.audit.application.ConversationIngestionService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/conversations")
public class ConversationIngestController {

    private final ConversationIngestionService ingestionService;

    public ConversationIngestController(ConversationIngestionService ingestionService) {
        this.ingestionService = ingestionService;
    }

    @PostMapping
    public ResponseEntity<AcceptanceResponse> accept(@Valid @RequestBody ConversationIngestRequest request) {
        AcceptedAudit accepted = ingestionService.accept(request);
        AcceptanceResponse body = new AcceptanceResponse(
                accepted.auditId(), accepted.status(), accepted.policyVersion(),
                accepted.acceptedAt(), accepted.duplicate());
        var location = UriComponentsBuilder.fromPath("/api/v1/audits/{auditId}")
                .queryParam("tenantId", request.tenantId())
                .buildAndExpand(accepted.auditId())
                .encode()
                .toUri();
        return ResponseEntity.accepted()
                .location(location)
                .body(body);
    }
}
