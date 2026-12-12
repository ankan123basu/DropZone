package com.ankan.flashsale.common.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ankan.flashsale.AbstractIntegrationTest;
import com.ankan.flashsale.auth.Role;
import com.ankan.flashsale.common.ratelimit.RateLimitProperties.Limit;
import io.github.bucket4j.distributed.proxy.ProxyManager;
import java.net.URI;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** The periods are long so that no token is refilled while a test runs. */
@TestPropertySource(properties = {
        "dropzone.rate-limit.auth-per-ip.requests=3", "dropzone.rate-limit.auth-per-ip.period=PT1H",
        "dropzone.rate-limit.purchase-per-user.requests=2", "dropzone.rate-limit.purchase-per-user.period=PT1H",
        "dropzone.rate-limit.purchase-per-ip.requests=3", "dropzone.rate-limit.purchase-per-ip.period=PT1H"})
class RateLimitTest extends AbstractIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    private final String ip = randomIp();
    private final UUID user = UUID.randomUUID();

    @Test
    void limitsLoginAttemptsPerIp() {
        for (int i = 0; i < 3; i++) {
            assertThat(login(ip)).hasStatus(401);
        }

        MvcTestResult limited = login(ip);

        assertRateLimited(limited);
        assertThat(Integer.parseInt(limited.getResponse().getHeader("Retry-After"))).isBetween(1, 1200);
        assertThat(login(randomIp())).hasStatus(401);
    }

    @Test
    void anEncodedPathDoesNotBypassTheLimit() {
        for (int i = 0; i < 3; i++) {
            login(ip);
        }

        assertRateLimited(login(URI.create("/api/%61uth/login"), ip));
    }

    @Test
    void limitsPurchasesPerUserEvenFromDifferentIps() {
        assertThat(purchase(user, randomIp())).hasStatus(409);
        assertThat(purchase(user, randomIp())).hasStatus(409);

        assertRateLimited(purchase(user, randomIp()));
        assertThat(purchase(UUID.randomUUID(), randomIp())).hasStatus(409);
    }

    @Test
    void limitsPurchasesPerIpAcrossUsers() {
        for (int i = 0; i < 3; i++) {
            assertThat(purchase(UUID.randomUUID(), ip)).hasStatus(409);
        }

        assertRateLimited(purchase(UUID.randomUUID(), ip));
    }

    @Test
    void oneUsersRejectedClicksDoNotUseUpTheSharedIpLimit() {
        for (int i = 0; i < 10; i++) {
            purchase(user, ip);
        }

        assertThat(purchase(UUID.randomUUID(), ip)).hasStatus(409);
    }

    @Test
    void letsRequestsThroughWhenRedisIsDown() {
        @SuppressWarnings("unchecked")
        ProxyManager<String> broken = mock(ProxyManager.class);
        when(broken.builder()).thenThrow(new IllegalStateException("redis down"));

        assertThatCode(() -> new RateLimiter(broken).check("any", new Limit(1, Duration.ofSeconds(1))))
                .doesNotThrowAnyException();
    }

    private MvcTestResult login(String fromIp) {
        return login(URI.create("/api/auth/login"), fromIp);
    }

    private MvcTestResult login(URI uri, String fromIp) {
        return mvc.post().uri(uri).remoteAddress(fromIp).contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\": \"nobody@example.com\", \"password\": \"guess\"}").exchange();
    }

    /** Targets a sale that does not exist, so a request that passes the limits gets SALE_NOT_ACTIVE (409). */
    private MvcTestResult purchase(UUID userId, String fromIp) {
        return mvc.post().uri("/api/sales/{id}/purchase", UUID.randomUUID()).remoteAddress(fromIp)
                .header("Authorization", bearer(userId, Role.USER))
                .header("Idempotency-Key", UUID.randomUUID())
                .exchange();
    }

    private static void assertRateLimited(MvcTestResult result) {
        assertThat(result).hasStatus(429).containsHeader("Retry-After");
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("RATE_LIMITED");
    }

    private static String randomIp() {
        var random = ThreadLocalRandom.current();
        return "198.18." + random.nextInt(256) + "." + random.nextInt(256);
    }
}
