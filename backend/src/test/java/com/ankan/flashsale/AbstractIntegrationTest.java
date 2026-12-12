package com.ankan.flashsale;

import com.ankan.flashsale.auth.Role;
import com.ankan.flashsale.auth.TokenService;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.lifecycle.Startables;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Base class for tests that need the full application and real infrastructure.
 *
 * <p>Containers are started once in a static block instead of with {@code @Testcontainers}, which would
 * stop them after each test class while Spring's cached context still points at them. Testcontainers
 * removes them when the JVM exits.
 *
 * <p>Postgres and Redis are shared between test classes, so a test must not assume that they start empty.
 */
@SpringBootTest(properties = "dropzone.jwt.secret=a-secret-that-only-the-tests-use-0123456789")
@AutoConfigureMockMvc
@ActiveProfiles("test")
public abstract class AbstractIntegrationTest {

    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    @ServiceConnection(name = "redis")
    static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);

    static {
        Startables.deepStart(POSTGRES, REDIS).join();
    }

    @Autowired
    private TokenService tokenService;

    /** A real signed token, so tests go through the same checks as production requests. */
    protected String bearer(UUID userId, Role role) {
        return "Bearer " + tokenService.issue(userId, role).accessToken();
    }

    protected String adminToken() {
        return bearer(UUID.randomUUID(), Role.ADMIN);
    }
}
