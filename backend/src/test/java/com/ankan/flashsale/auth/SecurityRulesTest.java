package com.ankan.flashsale.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.ankan.flashsale.AbstractIntegrationTest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

class SecurityRulesTest extends AbstractIntegrationTest {

    private static final String PURCHASE = "/api/sales/" + UUID.randomUUID() + "/purchase";

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private JwtEncoder encoder;

    @Autowired
    private JwtProperties properties;

    @Test
    void salesArePublic() {
        assertThat(mvc.get().uri("/api/sales")).hasStatusOk();
    }

    @Test
    void everythingElseNeedsALogin() {
        assertUnauthenticated(mvc.post().uri(PURCHASE).exchange());
        assertUnauthenticated(mvc.post().uri("/api/admin/products").exchange());
        assertUnauthenticated(mvc.get().uri("/api/some-future-endpoint").exchange());
    }

    @Test
    void adminEndpointsRejectNormalUsers() {
        var result = mvc.post().uri("/api/admin/products")
                .header("Authorization", bearer(UUID.randomUUID(), Role.USER)).exchange();

        assertThat(result).hasStatus(403).bodyJson().extractingPath("$.code").isEqualTo("FORBIDDEN");
    }

    @Test
    void rejectsTamperedAndExpiredTokens() {
        String valid = adminToken();
        assertUnauthenticated(getWith(valid.substring(0, valid.length() - 6) + "AAAAAA"));

        Clock threeHoursAgo = Clock.fixed(Instant.now().minus(Duration.ofHours(3)), ZoneOffset.UTC);
        String expired = new TokenService(encoder, properties, threeHoursAgo)
                .issue(UUID.randomUUID(), Role.ADMIN).accessToken();
        assertUnauthenticated(getWith("Bearer " + expired));
    }

    @Test
    void rejectsUnsignedTokens() {
        // {"alg":"none"} with {"iss":"dropzone","sub":"...","role":"ADMIN"} and an empty signature
        var base64 = Base64.getUrlEncoder().withoutPadding();
        String forged = base64.encodeToString("{\"alg\":\"none\"}".getBytes()) + "."
                + base64.encodeToString("""
                        {"iss":"dropzone","sub":"%s","role":"ADMIN","exp":4102444800}"""
                        .formatted(UUID.randomUUID()).getBytes()) + ".";

        assertUnauthenticated(getWith("Bearer " + forged));
    }

    @Test
    void corsAllowsOnlyTheFrontend() {
        assertThat(preflightFrom("http://localhost:5173"))
                .hasStatusOk()
                .hasHeader("Access-Control-Allow-Origin", "http://localhost:5173");
        assertThat(preflightFrom("https://evil.example")).hasStatus(403);
    }

    private MvcTestResult getWith(String authorization) {
        return mvc.get().uri("/api/nope").header("Authorization", authorization).exchange();
    }

    private MvcTestResult preflightFrom(String origin) {
        return mvc.options().uri(PURCHASE)
                .header("Origin", origin)
                .header("Access-Control-Request-Method", "POST")
                .header("Access-Control-Request-Headers", "Authorization, Idempotency-Key")
                .exchange();
    }

    private static void assertUnauthenticated(MvcTestResult result) {
        assertThat(result).hasStatus(401).hasHeader("WWW-Authenticate", "Bearer");
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("UNAUTHENTICATED");
    }
}
