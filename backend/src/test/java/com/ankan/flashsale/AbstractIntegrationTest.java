package com.ankan.flashsale;

import com.ankan.flashsale.auth.Role;
import com.ankan.flashsale.auth.TokenService;
import com.ankan.flashsale.inventory.SaleKeys;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.lifecycle.Startables;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Base class for tests that need the full application and real infrastructure.
 *
 * <p>Containers are started once in a static block instead of with {@code @Testcontainers}, which would
 * stop them after each test class while Spring's cached context still points at them. Testcontainers
 * removes them when the JVM exits.
 *
 * <p>Tests that need the worker extend {@link AbstractWorkerTest} instead.
 *
 * <p>Postgres, Redis and Kafka are shared between test classes, so a test must not assume that they start empty.
 */
@SpringBootTest(properties = {
        "dropzone.jwt.secret=a-secret-that-only-the-tests-use-0123456789",
        // No consumers or jobs here, or they would interfere with tests that check a single step.
        "dropzone.role=api"})
@AutoConfigureMockMvc
@ActiveProfiles("test")
public abstract class AbstractIntegrationTest {

    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    @ServiceConnection(name = "redis")
    static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);

    @ServiceConnection
    static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.3.2")
            // Testcontainers copies Kafka's start script into the running container. Now and then the script is run
            // before the copy is complete, and the container stops with exit code 126.
            .withStartupAttempts(3);

    static {
        Startables.deepStart(POSTGRES, REDIS, KAFKA).join();
    }

    @Autowired
    private TokenService tokenService;

    @Autowired
    private StringRedisTemplate redisTemplate;

    /** Puts users straight past the waiting room, for tests about what happens after it. */
    protected void admit(UUID saleId, UUID... users) {
        String key = new SaleKeys(saleId).admitted();
        long until = Instant.now().plusSeconds(600).toEpochMilli();
        for (UUID user : users) {
            redisTemplate.opsForZSet().add(key, user.toString(), until);
        }
        redisTemplate.expire(key, Duration.ofHours(1));
    }

    /** A real signed token, so tests go through the same checks as production requests. */
    protected String bearer(UUID userId, Role role) {
        return "Bearer " + tokenService.issue(userId, role).accessToken();
    }

    protected String adminToken() {
        return bearer(UUID.randomUUID(), Role.ADMIN);
    }
}
