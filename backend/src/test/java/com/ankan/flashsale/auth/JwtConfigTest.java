package com.ankan.flashsale.auth;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class JwtConfigTest {

    @Test
    void refusesAShortSecret() {
        assertThatThrownBy(() -> new JwtProperties("too-short", Duration.ofHours(1)))
                .hasMessageContaining("at least 32 bytes");
    }

    @Test
    void refusesTheExampleSecretInProduction() {
        var example = new JwtProperties("local-dev-only-secret-change-me-before-deploying", Duration.ofHours(1));
        var production = new MockEnvironment();
        production.setActiveProfiles("prod");

        assertThatThrownBy(() -> new JwtConfig().jwtEncoder(example, production))
                .hasMessageContaining("example value");
    }
}
