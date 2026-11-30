package com.tutorbridge.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tutorbridge.config.JwtConfig;
import com.tutorbridge.config.JwtProperties;
import com.tutorbridge.user.Role;
import com.tutorbridge.user.User;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.test.util.ReflectionTestUtils;

class JwtServiceTest {

    private static final String VALID_SECRET = "test-jwt-secret-key-at-least-32-bytes-long";

    @Test
    void jwtPropertiesRejectsSecretsShorterThan32Bytes() {
        assertThatThrownBy(() -> new JwtProperties("too-short-secret", "tutorbridge", 60))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("32 bytes");
    }

    @Test
    void issueGeneratesValidHs256JwtWithClaimsAndJti() {
        JwtProperties properties = new JwtProperties(VALID_SECRET, "tutorbridge", 60);
        JwtConfig config = new JwtConfig();
        JwtEncoder encoder = config.jwtEncoder(properties);
        JwtDecoder decoder = config.jwtDecoder(properties);
        Clock fixedClock = Clock.fixed(Instant.now(), ZoneOffset.UTC);

        JwtService jwtService = new JwtService(encoder, properties, fixedClock);
        User user = new User("Tariq Hasan", "tariq@example.com", "$2a$12$hash", "01711000111", Role.TUTOR);
        ReflectionTestUtils.setField(user, "id", 15L);

        String token = jwtService.issue(user);
        Jwt decoded = decoder.decode(token);

        assertThat(JwtService.userId(decoded)).isEqualTo(15L);
        assertThat(JwtService.role(decoded)).isEqualTo(Role.TUTOR);
        assertThat(decoded.getClaimAsString("name")).isEqualTo("Tariq Hasan");
        assertThat(decoded.getId()).isNotBlank();
        assertThat(decoded.getClaimAsString("iss")).isEqualTo("tutorbridge");
        assertThat(decoded.getExpiresAt()).isEqualTo(decoded.getIssuedAt().plusSeconds(3600));
    }
}
