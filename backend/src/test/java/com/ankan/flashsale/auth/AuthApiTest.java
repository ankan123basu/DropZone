package com.ankan.flashsale.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.ankan.flashsale.AbstractIntegrationTest;
import com.jayway.jsonpath.JsonPath;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

class AuthApiTest extends AbstractIntegrationTest {

    private static final String PASSWORD = "correct-horse";

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private UserRepository users;

    // Its own address per test, so the tests do not use up each other's rate limit
    private final String ip = "2001:db8::" + Integer.toHexString(ThreadLocalRandom.current().nextInt(1, 65_536));
    private final String email = "buyer-" + UUID.randomUUID() + "@example.com";

    @Test
    void registersAUserWithAHashedPasswordAndTheUserRole() {
        var result = send("register", email, PASSWORD);

        assertThat(result).hasStatus(201).bodyJson().extractingPath("$.role").isEqualTo("USER");
        User saved = users.findByEmail(email).orElseThrow();
        assertThat(saved.getPasswordHash()).startsWith("$2").doesNotContain(PASSWORD);
    }

    @Test
    void theTokenFromLoginWorks() throws Exception {
        send("register", email, PASSWORD);

        var result = send("login", email.toUpperCase(), PASSWORD);

        assertThat(result).hasStatusOk();
        String token = JsonPath.read(result.getResponse().getContentAsString(), "$.accessToken");
        // 404 rather than 401: the user got past the login check and no such page exists.
        assertThat(mvc.get().uri("/api/nope").header("Authorization", "Bearer " + token)).hasStatus(404);
    }

    @Test
    void wrongPasswordAndUnknownEmailLookTheSame() {
        send("register", email, PASSWORD);

        for (MvcTestResult result : new MvcTestResult[] {
                send("login", email, "wrong-password"), send("login", "nobody@example.com", PASSWORD)}) {
            assertThat(result).hasStatus(401);
            assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("INVALID_CREDENTIALS");
            assertThat(result).bodyJson().extractingPath("$.detail").isEqualTo("Wrong email or password.");
        }
    }

    @Test
    void anEmailCanOnlyBeUsedOnce() {
        send("register", email, PASSWORD);

        assertThat(send("register", email.toUpperCase(), PASSWORD))
                .hasStatus(409)
                .bodyJson().extractingPath("$.code").isEqualTo("EMAIL_TAKEN");
    }

    @Test
    void rejectsInvalidRegistrations() {
        assertThat(send("register", "not-an-email", PASSWORD)).hasStatus(400);
        assertThat(send("register", email, "short")).hasStatus(400);
        assertThat(send("register", email, "x".repeat(73))).hasStatus(400).bodyText().contains("72 bytes");
        assertThat(users.findByEmail(email)).isEmpty();
    }

    private MvcTestResult send(String action, String email, String password) {
        return mvc.post().uri("/api/auth/" + action).remoteAddress(ip)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\": \"%s\", \"password\": \"%s\"}".formatted(email, password))
                .exchange();
    }
}
