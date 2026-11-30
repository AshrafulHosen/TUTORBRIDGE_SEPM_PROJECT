package com.tutorbridge.config;

import java.nio.charset.StandardCharsets;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Strongly typed JWT configuration properties requiring an HS256 secret of at least 32 bytes.
 */
@ConfigurationProperties(prefix = "app.jwt")
public record JwtProperties(String secret, String issuer, long ttlMinutes) {

    public JwtProperties {
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("app.jwt.secret must be at least 32 bytes for HS256.");
        }
        if (issuer == null || issuer.isBlank()) {
            issuer = "tutorbridge";
        }
        if (ttlMinutes <= 0) {
            ttlMinutes = 60;
        }
    }
}
