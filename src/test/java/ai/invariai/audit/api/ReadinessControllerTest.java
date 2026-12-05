package ai.invariai.audit.api;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class ReadinessControllerTest {

    @Test
    void readinessReturnsServiceIdentity() {
        var response = new ReadinessController().readiness();

        assertEquals("ready", response.get("status"));
        assertEquals("yubi-safety-auditor", response.get("service"));
    }
}
