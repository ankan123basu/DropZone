package com.ankan.flashsale;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

class FlashSaleApplicationTest extends AbstractIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private JdbcClient jdbc;

    @Test
    void flywayCreatesTheSchema() {
        var tables = jdbc.sql("SELECT table_name FROM information_schema.tables WHERE table_schema = 'public'")
                .query(String.class)
                .list();

        assertThat(tables).contains("users", "products", "sales", "orders", "payments", "outbox_events");
    }

    @Test
    void readinessProbeIsUp() {
        assertThat(mvc.get().uri("/actuator/health/readiness"))
                .hasStatusOk()
                .bodyJson().extractingPath("$.status").isEqualTo("UP");
    }

    @Test
    void publishesTheApiDocs() {
        assertThat(mvc.get().uri("/v3/api-docs"))
                .hasStatusOk()
                .bodyJson().extractingPath("$.info.title").isEqualTo("DropZone API");
    }

    @Test
    void unknownPathsReturnProblemDetails() {
        assertThat(mvc.get().uri("/api/nope").header("Authorization", adminToken()))
                .hasStatus(404)
                .bodyJson().extractingPath("$.code").isEqualTo("NOT_FOUND");
    }

    @Test
    void naiveEndpointIsAbsentOutsideItsProfile() {
        assertThat(mvc.post().uri("/api/naive/sales/00000000-0000-0000-0000-000000000000/purchase"))
                .hasStatus(404)
                .bodyJson().extractingPath("$.detail").asString().startsWith("No static resource");
    }
}
