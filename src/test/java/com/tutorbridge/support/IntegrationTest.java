package com.tutorbridge.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tutorbridge.auth.dto.AuthDtos.LoginRequest;
import com.tutorbridge.auth.dto.AuthDtos.RegisterRequest;
import com.tutorbridge.user.Role;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.containers.PostgreSQLContainer;

/**
 * Shared integration test base using a singleton PostgreSQL Testcontainer and full MockMvc stack.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public abstract class IntegrationTest {

    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    private static final AtomicInteger SEQ = new AtomicInteger(1);

    static {
        POSTGRES.start();
    }

    @Autowired
    protected MockMvc mockMvc;

    @Autowired
    protected ObjectMapper objectMapper;

    @Value("${app.admin.email}")
    private String adminEmail;

    @Value("${app.admin.password}")
    private String adminPassword;

    protected ResultActions call(HttpMethod method, String path, String token, Object body) throws Exception {
        MockHttpServletRequestBuilder builder = request(method, path);
        if (token != null && !token.isBlank()) {
            builder.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        }
        if (body != null) {
            builder.contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(body));
        }
        return mockMvc.perform(builder);
    }

    protected ResultActions ok(ResultActions actions) throws Exception {
        return actions.andExpect(status().is2xxSuccessful());
    }

    protected String register(String name, String email, String password, String phone, Role role) throws Exception {
        MvcResult result = call(
                HttpMethod.POST,
                "/api/auth/register",
                null,
                new RegisterRequest(name, email, password, phone, role))
                .andExpect(status().isCreated())
                .andReturn();
        return extractToken(result);
    }

    protected String guardian() throws Exception {
        int id = SEQ.getAndIncrement();
        return register(
                "Guardian " + id,
                "guardian" + id + "@test.local",
                "Secret123",
                "0171100" + String.format("%04d", id),
                Role.GUARDIAN);
    }

    protected String tutor() throws Exception {
        int id = SEQ.getAndIncrement();
        return register(
                "Tutor " + id,
                "tutor" + id + "@test.local",
                "Secret123",
                "0181100" + String.format("%04d", id),
                Role.TUTOR);
    }

    protected String login(String email, String password) throws Exception {
        MvcResult result = call(HttpMethod.POST, "/api/auth/login", null, new LoginRequest(email, password))
                .andExpect(status().isOk())
                .andReturn();
        return extractToken(result);
    }

    protected String adminToken() throws Exception {
        return login(adminEmail, adminPassword);
    }

    protected JsonNode json(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    private String extractToken(MvcResult result) throws Exception {
        return json(result).get("token").asText();
    }
}
