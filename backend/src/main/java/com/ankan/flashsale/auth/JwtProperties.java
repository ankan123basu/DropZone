package com.ankan.flashsale.auth;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("dropzone.jwt")
public record JwtProperties(String secret, Duration ttl) {

    public JwtProperties {
        // HS256 signatures are only as strong as their key, so a short one must stop startup.
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalArgumentException("JWT_SECRET must be at least 32 bytes long");
        }
    }

    /** Keeps the secret out of logs and error messages. */
    @Override
    public String toString() {
        return "JwtProperties[secret=***, ttl=" + ttl + "]";
    }
}
