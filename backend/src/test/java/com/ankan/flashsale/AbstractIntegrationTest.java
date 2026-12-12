package com.ankan.flashsale;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Base class for tests that need the full application and real infrastructure.
 *
 * <p>Containers are started once in a static block instead of with {@code @Testcontainers}, which would
 * stop them after each test class while Spring's cached context still points at them. Testcontainers
 * removes them when the JVM exits.
 *
 * <p>The database is shared between test classes, so a test must not assume that tables start empty.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public abstract class AbstractIntegrationTest {

    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    static {
        POSTGRES.start();
    }
}
