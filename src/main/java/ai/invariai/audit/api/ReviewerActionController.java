package ai.invariai.audit.api;

import ai.invariai.audit.persistence.ReviewerActionRepository;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/audits/{auditId}/actions")
public class ReviewerActionController {

    private final ReviewerActionRepository repository;

    public ReviewerActionController(ReviewerActionRepository repository) {
        this.repository = repository;
    }

    @GetMapping
    public List<ReviewerActionItem> list(
            @PathVariable UUID auditId, @RequestParam String tenantId) {
        return repository.list(auditId, tenantId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ReviewerActionItem append(
            @PathVariable UUID auditId,
            @RequestParam String tenantId,
            Authentication authentication,
            @Valid @RequestBody ReviewerActionRequest request) {
        return repository.append(auditId, tenantId, authentication.getName(), request);
    }
}
