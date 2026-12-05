package ai.invariai.audit.config;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.MOCK,
        properties = {"audit.demo.seed=true", "audit.worker.enabled=false"})
class DemoDataSeederTest {

    @Autowired
    private DemoDataSeeder seeder;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void seedsSyntheticCasesIdempotently() throws Exception {
        seeder.run(new DefaultApplicationArguments(new String[0]));
        assertEquals(5, countDemoRows());
    }

    private int countDemoRows() {
        return jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM audits WHERE tenant_id = 'tenant-demo' AND conversation_id LIKE 'demo-%'",
                Integer.class);
    }
}
