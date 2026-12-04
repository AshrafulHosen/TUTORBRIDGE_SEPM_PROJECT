package com.tutorbridge.monitoring;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.tutorbridge.application.dto.ApplicationDtos.ApplyRequest;
import com.tutorbridge.auth.dto.AuthDtos.LoginRequest;
import com.tutorbridge.common.event.DomainEvents.PostPublished;
import com.tutorbridge.demo.DemoMode;
import com.tutorbridge.demo.dto.DemoDtos.DemoRequest;
import com.tutorbridge.support.IntegrationTest;
import com.tutorbridge.user.Role;
import com.tutorbridge.user.dto.ProfileDtos.UpdateTutorProfileRequest;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpMethod;
import org.springframework.transaction.support.TransactionTemplate;

@AutoConfigureObservability
class MonitoringIT extends IntegrationTest {

    @Autowired ApplicationEventPublisher events;
    @Autowired TransactionTemplate transactions;

    @Test
    void actuatorExposesOnlyConfiguredMonitoringEndpointsWithExistingSecurityRules() throws Exception {
        call(HttpMethod.GET, "/actuator/health", null, null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("UP"));
        call(HttpMethod.GET, "/actuator/prometheus", null, null).andExpect(status().isOk());
        call(HttpMethod.GET, "/actuator/info", null, null).andExpect(status().isUnauthorized());
        call(HttpMethod.GET, "/actuator/metrics", null, null).andExpect(status().isUnauthorized());
        String guardian = guardian();
        call(HttpMethod.GET, "/actuator/info", guardian, null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.app.name").value("TutorBridge"));
        call(HttpMethod.GET, "/actuator/metrics", guardian, null).andExpect(status().isOk());
        call(HttpMethod.GET, "/actuator/env", guardian, null).andExpect(status().isNotFound());
    }

    @Test
    void committedPostCreationIncrementsExportedCounterAndOpenGauge() throws Exception {
        String guardian = guardian();
        double before = metric("tutorbridge_posts_total");
        double openBefore = metric("tutorbridge_posts_open");

        long postId = createPost(guardian);

        String exposition = scrape();
        assertThat(exposition).contains("tutorbridge_posts_total");
        assertThat(metric("tutorbridge_posts_total")).isEqualTo(before + 1);
        assertThat(metric("tutorbridge_posts_open")).isEqualTo(openBefore + 1);
        call(HttpMethod.PATCH, "/api/posts/" + postId + "/close", guardian, null)
                .andExpect(status().isOk());
        assertThat(metric("tutorbridge_posts_open")).isEqualTo(openBefore);
    }

    @Test
    void submittedAndAcceptedApplicationsCountOnceAndInvalidTransitionDoesNotCount() throws Exception {
        String guardian = guardian();
        String tutor = tutor();
        call(HttpMethod.PUT, "/api/tutors/me/profile", tutor, new UpdateTutorProfileRequest(
                null, null, "KUET", null, List.of("Mathematics"), List.of("Class 9"),
                List.of("Bangla"), List.of("Sonadanga"), 4000, 7000))
                .andExpect(status().isOk());
        long postId = createPost(guardian);
        double submittedBefore = metric("tutorbridge_applications_submitted_total");
        double acceptedBefore = metric("tutorbridge_applications_accepted_total");

        long applicationId = json(call(HttpMethod.POST, "/api/posts/" + postId + "/applications",
                tutor, new ApplyRequest("Ready to teach"))
                .andExpect(status().isCreated()).andReturn()).get("id").asLong();
        assertThat(metric("tutorbridge_applications_submitted_total")).isEqualTo(submittedBefore + 1);
        call(HttpMethod.POST, "/api/posts/" + postId + "/applications", tutor, new ApplyRequest("Duplicate"))
                .andExpect(status().isConflict());
        assertThat(metric("tutorbridge_applications_submitted_total")).isEqualTo(submittedBefore + 1);

        call(HttpMethod.POST, "/api/applications/" + applicationId + "/shortlist", guardian, null)
                .andExpect(status().isOk());
        call(HttpMethod.POST, "/api/applications/" + applicationId + "/demo", guardian,
                new DemoRequest(Instant.now().plusSeconds(86400), DemoMode.ONLINE, "Meeting", null))
                .andExpect(status().isCreated());
        call(HttpMethod.POST, "/api/applications/" + applicationId + "/accept", guardian, null)
                .andExpect(status().isOk());
        assertThat(metric("tutorbridge_applications_accepted_total")).isEqualTo(acceptedBefore + 1);
        call(HttpMethod.POST, "/api/applications/" + applicationId + "/accept", guardian, null)
                .andExpect(status().isConflict());
        assertThat(metric("tutorbridge_applications_accepted_total")).isEqualTo(acceptedBefore + 1);
    }

    @Test
    void loginCountersReflectSuccessAndFailedAuthenticationWithoutSensitiveLabels() throws Exception {
        String email = "metrics-" + UUID.randomUUID() + "@test.local";
        register("Metrics Guardian", email, "Secret123", "01711000876", Role.GUARDIAN);
        double successBefore = metric("tutorbridge_logins_total", "result=\"success\"");
        double failureBefore = metric("tutorbridge_logins_total", "result=\"failure\"");

        call(HttpMethod.POST, "/api/auth/login", null, new LoginRequest(email, "Secret123"))
                .andExpect(status().isOk());
        call(HttpMethod.POST, "/api/auth/login", null, new LoginRequest(email, "Wrong123"))
                .andExpect(status().isUnauthorized());

        assertThat(metric("tutorbridge_logins_total", "result=\"success\""))
                .isEqualTo(successBefore + 1);
        assertThat(metric("tutorbridge_logins_total", "result=\"failure\""))
                .isEqualTo(failureBefore + 1);
        assertThat(scrape()).doesNotContain(email);
    }

    @Test
    void rolledBackBusinessEventDoesNotIncrementCounter() throws Exception {
        double before = metric("tutorbridge_posts_total");
        assertThatThrownBy(() -> transactions.executeWithoutResult(ignored -> {
            events.publishEvent(new PostPublished(999999L, "Rollback", 999999L, List.of()));
            throw new IllegalStateException("roll back");
        })).isInstanceOf(IllegalStateException.class);
        assertThat(metric("tutorbridge_posts_total")).isEqualTo(before);
    }

    private long createPost(String guardian) throws Exception {
        return json(call(HttpMethod.POST, "/api/posts", guardian, Map.of(
                "title", "Monitoring Math " + UUID.randomUUID(),
                "subjects", List.of("Mathematics"),
                "area", "Sonadanga",
                "classLevel", "Class 9",
                "medium", "Bangla",
                "salary", 5000,
                "daysPerWeek", 4))
                .andExpect(status().isCreated()).andReturn()).get("post").get("id").asLong();
    }

    private String scrape() throws Exception {
        return call(HttpMethod.GET, "/actuator/prometheus", null, null)
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private double metric(String name, String... labelContains) throws Exception {
        for (String line : scrape().split("\\R")) {
            if (!line.startsWith(name + "{") && !line.startsWith(name + " ")) {
                continue;
            }
            boolean matches = true;
            for (String label : labelContains) {
                matches &= line.contains(label);
            }
            if (matches) {
                return Double.parseDouble(line.substring(line.lastIndexOf(' ') + 1).trim());
            }
        }
        throw new AssertionError("Metric not exported: " + name);
    }
}
