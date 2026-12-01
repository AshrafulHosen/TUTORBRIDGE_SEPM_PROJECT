package com.tutorbridge.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.tutorbridge.auth.dto.AuthDtos.LoginRequest;
import com.tutorbridge.auth.dto.AuthDtos.RegisterRequest;
import com.tutorbridge.support.IntegrationTest;
import com.tutorbridge.user.Role;
import com.tutorbridge.user.User;
import com.tutorbridge.user.UserRepository;
import com.tutorbridge.user.UserStatus;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;

class AuthIT extends IntegrationTest {

    @Autowired
    private UserRepository userRepository;

    @Test
    void registerLoginAndMeFlowWithBcrypt12AndCspHeader() throws Exception {
        String email = uniqueEmail("flow");
        String regToken = register("Farhana Akter", email, "Secret123", "+880 1711-000111", Role.GUARDIAN);

        User saved = userRepository.findByEmailIgnoreCase(email).orElseThrow();
        assertThat(saved.getPasswordHash()).startsWith("$2a$12$");
        assertThat(saved.getPhone()).isEqualTo("01711000111");

        String loginToken = login(email, "Secret123");

        ok(call(HttpMethod.GET, "/api/auth/me", regToken, null))
                .andExpect(header().string("Content-Security-Policy", containsString("script-src 'self'")))
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.role").value("GUARDIAN"));

        ok(call(HttpMethod.GET, "/api/auth/me", loginToken, null))
                .andExpect(jsonPath("$.name").value("Farhana Akter"));
    }

    @Test
    void duplicateEmailReturns409() throws Exception {
        String email = uniqueEmail("dup");
        register("User One", email, "Secret123", "01711000112", Role.TUTOR);

        call(HttpMethod.POST, "/api/auth/register", null,
                new RegisterRequest("User Two", email, "Secret123", "01711000113", Role.TUTOR))
                .andExpect(status().isConflict());
    }

    @Test
    void wrongPasswordAndUnknownEmailReturn401WithSameMessage() throws Exception {
        String email = uniqueEmail("creds");
        register("Sadia Islam", email, "Secret123", "01711000114", Role.GUARDIAN);

        String wrongDetail = call(HttpMethod.POST, "/api/auth/login", null, new LoginRequest(email, "Wrong123"))
                .andExpect(status().isUnauthorized())
                .andReturn().getResponse().getContentAsString();

        String unknownDetail = call(HttpMethod.POST, "/api/auth/login", null,
                new LoginRequest(uniqueEmail("missing"), "Wrong123"))
                .andExpect(status().isUnauthorized())
                .andReturn().getResponse().getContentAsString();

        assertThat(objectMapper.readTree(wrongDetail).get("detail").asText())
                .isEqualTo(objectMapper.readTree(unknownDetail).get("detail").asText());
    }

    @Test
    void weakPasswordAndAdminSelfRegistrationReturn400() throws Exception {
        call(HttpMethod.POST, "/api/auth/register", null,
                new RegisterRequest("Weak User", uniqueEmail("weak"), "weak", "01711000115", Role.GUARDIAN))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.password").exists());

        call(HttpMethod.POST, "/api/auth/register", null,
                new RegisterRequest("Admin Fake", uniqueEmail("admin"), "Secret123", "01711000116", Role.ADMIN))
                .andExpect(status().isBadRequest());
    }

    @Test
    void missingOrInvalidTokenReturns401() throws Exception {
        call(HttpMethod.GET, "/api/auth/me", null, null)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Please sign in to continue."));

        call(HttpMethod.GET, "/api/auth/me", "invalid.jwt.token", null)
                .andExpect(status().isUnauthorized());
    }

    @Test
    void guardianCallingAdminEndpointReturns403WhileSeededAdminIsAuthorized() throws Exception {
        String guardianToken = guardian();

        call(HttpMethod.GET, "/api/admin/stats", guardianToken, null)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));

        // Seeded admin passes the ROLE_ADMIN security filter (404 only because AdminController lands on Day 4)
        call(HttpMethod.GET, "/api/admin/stats", adminToken(), null)
                .andExpect(status().isNotFound());
    }

    @Test
    void sixthFailedLoginAttemptReturns429WithRetryAfter() throws Exception {
        String email = uniqueEmail("ratelimit");
        register("Rate User", email, "Secret123", "01711000117", Role.GUARDIAN);

        for (int i = 0; i < 5; i++) {
            call(HttpMethod.POST, "/api/auth/login", null, new LoginRequest(email, "WrongPass1"))
                    .andExpect(status().isUnauthorized());
        }

        call(HttpMethod.POST, "/api/auth/login", null, new LoginRequest(email, "WrongPass1"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"));
    }

    @Test
    void logoutRevokesTokenImmediately() throws Exception {
        String token = tutor();

        ok(call(HttpMethod.GET, "/api/auth/me", token, null));
        call(HttpMethod.POST, "/api/auth/logout", token, null)
                .andExpect(status().isNoContent());

        call(HttpMethod.GET, "/api/auth/me", token, null)
                .andExpect(status().isUnauthorized());
    }

    @Test
    void suspendedUserTokenIsRejectedOnNextRequest() throws Exception {
        String email = uniqueEmail("suspended");
        String token = register("Spam User", email, "Secret123", "01711000118", Role.TUTOR);

        User user = userRepository.findByEmailIgnoreCase(email).orElseThrow();
        user.setStatus(UserStatus.SUSPENDED);
        userRepository.save(user);

        call(HttpMethod.GET, "/api/auth/me", token, null)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Your account has been suspended."));
    }

    private static String uniqueEmail(String prefix) {
        return prefix + "-" + UUID.randomUUID() + "@test.local";
    }
}
