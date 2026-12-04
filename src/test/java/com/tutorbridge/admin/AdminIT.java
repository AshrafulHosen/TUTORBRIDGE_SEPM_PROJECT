package com.tutorbridge.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.tutorbridge.catalog.AreaRepository;
import com.tutorbridge.catalog.SubjectRepository;
import com.tutorbridge.application.Application;
import com.tutorbridge.application.ApplicationRepository;
import com.tutorbridge.support.IntegrationTest;
import com.tutorbridge.tuition.TuitionPost;
import com.tutorbridge.tuition.TuitionPostRepository;
import com.tutorbridge.user.Role;
import com.tutorbridge.user.User;
import com.tutorbridge.user.UserRepository;
import java.util.Set;
import java.util.UUID;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.sql.Timestamp;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;

class AdminIT extends IntegrationTest {
    @Autowired UserRepository users;
    @Autowired AuditLogRepository audits;
    @Autowired TuitionPostRepository posts;
    @Autowired AreaRepository areas;
    @Autowired SubjectRepository subjects;
    @Autowired ApplicationRepository applications;
    @Autowired JdbcTemplate jdbc;

    @Test
    void everyAdminEndpointRequiresAuthenticationAndAdminRole() throws Exception {
        String guardian = guardian();
        String tutor = tutor();
        String[] paths = {"/api/admin/stats", "/api/admin/users", "/api/admin/posts", "/api/admin/audit"};
        for (String path : paths) {
            call(HttpMethod.GET, path, null, null).andExpect(status().isUnauthorized());
            call(HttpMethod.GET, path, guardian, null).andExpect(status().isForbidden());
            call(HttpMethod.GET, path, tutor, null).andExpect(status().isForbidden());
        }
        String[] mutations = {"verify", "suspend", "restore"};
        for (String action : mutations) {
            String path = "/api/admin/users/999999/" + action;
            call(HttpMethod.POST, path, null, null).andExpect(status().isUnauthorized());
            call(HttpMethod.POST, path, guardian, null).andExpect(status().isForbidden());
            call(HttpMethod.POST, path, tutor, null).andExpect(status().isForbidden());
        }
    }

    @Test
    void verifiesTutorFiltersPendingUsersAndAuditsOnlySuccessfulAction() throws Exception {
        String email = "pending-" + UUID.randomUUID() + "@test.local";
        register("Pending Tutor", email, "Secret123", "01711000091", Role.TUTOR);
        User tutor = users.findByEmailIgnoreCase(email).orElseThrow();
        String admin = adminToken();
        String search = "/api/admin/users?q=" + email + "&role=TUTOR&pending=true";

        call(HttpMethod.GET, search, admin, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(tutor.getId()))
                .andExpect(jsonPath("$.content[0].verified").value(false))
                .andExpect(jsonPath("$.content[0].passwordHash").doesNotExist());
        call(HttpMethod.POST, "/api/admin/users/" + tutor.getId() + "/verify", admin, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verified").value(true));
        call(HttpMethod.GET, search, admin, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isEmpty());
        long auditCount = audits.count();
        call(HttpMethod.POST, "/api/admin/users/" + tutor.getId() + "/verify", admin, null)
                .andExpect(status().isConflict());
        assertThat(audits.count()).isEqualTo(auditCount);
        assertThat(audits.findAllByOrderByCreatedAtDesc()).anyMatch(entry ->
                entry.getTargetId().equals(tutor.getId()) && entry.getAction().equals("VERIFY_TUTOR"));

        String guardianEmail = "cannot-verify-" + UUID.randomUUID() + "@test.local";
        register("Guardian", guardianEmail, "Secret123", "01711000092", Role.GUARDIAN);
        long guardianId = users.findByEmailIgnoreCase(guardianEmail).orElseThrow().getId();
        call(HttpMethod.POST, "/api/admin/users/" + guardianId + "/verify", admin, null)
                .andExpect(status().isConflict());
        call(HttpMethod.POST, "/api/admin/users/99999999/verify", admin, null)
                .andExpect(status().isNotFound());
    }

    @Test
    void suspensionInvalidatesOldTokenAndRestorationReactivatesIt() throws Exception {
        String email = "moderated-" + UUID.randomUUID() + "@test.local";
        String token = register("Moderated Guardian", email, "Secret123", "01711000093", Role.GUARDIAN);
        long id = users.findByEmailIgnoreCase(email).orElseThrow().getId();
        String admin = adminToken();
        long adminId = json(call(HttpMethod.GET, "/api/auth/me", admin, null)
                .andExpect(status().isOk()).andReturn()).get("id").asLong();

        call(HttpMethod.POST, "/api/admin/users/" + adminId + "/suspend", admin, null)
                .andExpect(status().isConflict());
        call(HttpMethod.POST, "/api/admin/users/" + id + "/suspend", admin, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUSPENDED"));
        call(HttpMethod.GET, "/api/auth/me", token, null).andExpect(status().isUnauthorized());
        call(HttpMethod.POST, "/api/admin/users/" + id + "/suspend", admin, null)
                .andExpect(status().isConflict());
        call(HttpMethod.POST, "/api/admin/users/" + id + "/restore", admin, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));
        call(HttpMethod.GET, "/api/auth/me", token, null).andExpect(status().isOk());

        assertThat(audits.findAllByOrderByCreatedAtDesc()).filteredOn(entry -> id == entry.getTargetId())
                .extracting(AuditLog::getAction).contains("SUSPEND_USER", "RESTORE_USER");
        call(HttpMethod.GET, "/api/admin/audit", admin, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].action").value("RESTORE_USER"));
    }

    @Test
    void statsAndPostsReflectPersistedDataWithFourteenChronologicalDays() throws Exception {
        String admin = adminToken();
        var before = json(call(HttpMethod.GET, "/api/admin/stats", admin, null)
                .andExpect(status().isOk()).andReturn());
        String email = "stats-" + UUID.randomUUID() + "@test.local";
        register("Stats Guardian", email, "Secret123", "01711000094", Role.GUARDIAN);
        User guardian = users.findByEmailIgnoreCase(email).orElseThrow();
        TuitionPost post = posts.saveAndFlush(new TuitionPost(guardian,
                areas.findByNameIgnoreCase("Sonadanga").orElseThrow(),
                Set.of(subjects.findByNameIgnoreCase("Mathematics").orElseThrow()),
                "Admin Listing Post", "Class 9", "Bangla", 5000, 4, null));

        var after = json(call(HttpMethod.GET, "/api/admin/stats", admin, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.applicationsPerDay.length()").value(14))
                .andReturn());
        assertThat(after.get("usersByRole").get("GUARDIAN").asLong())
                .isEqualTo(before.get("usersByRole").get("GUARDIAN").asLong() + 1);
        assertThat(after.get("postsByStatus").get("OPEN").asLong())
                .isEqualTo(before.get("postsByStatus").get("OPEN").asLong() + 1);
        for (int i = 1; i < 14; i++) {
            assertThat(after.get("applicationsPerDay").get(i).get("date").asText())
                    .isGreaterThan(after.get("applicationsPerDay").get(i - 1).get("date").asText());
        }
        call(HttpMethod.GET, "/api/admin/posts?q=ignored", admin, null)
                .andExpect(status().isOk());
        var listed = json(call(HttpMethod.GET, "/api/admin/posts?size=100", admin, null)
                .andExpect(status().isOk()).andReturn());
        assertThat(listed.get("content").toString()).contains("Admin Listing Post", guardian.getName());
        assertThat(posts.findById(post.getId())).isPresent();
    }

    @Test
    void applicationCountsUseDhakaMidnightRatherThanUtcMidnight() throws Exception {
        String admin = adminToken();
        var before = json(call(HttpMethod.GET, "/api/admin/stats", admin, null)
                .andExpect(status().isOk()).andReturn());
        String guardianEmail = "chart-guardian-" + UUID.randomUUID() + "@test.local";
        register("Chart Guardian", guardianEmail, "Secret123", "01711000095", Role.GUARDIAN);
        User guardian = users.findByEmailIgnoreCase(guardianEmail).orElseThrow();
        TuitionPost post = posts.saveAndFlush(new TuitionPost(guardian,
                areas.findByNameIgnoreCase("Sonadanga").orElseThrow(),
                Set.of(subjects.findByNameIgnoreCase("Mathematics").orElseThrow()),
                "Chart Post", "Class 9", "Bangla", 5000, 4, null));
        String firstEmail = "chart-tutor-one-" + UUID.randomUUID() + "@test.local";
        String secondEmail = "chart-tutor-two-" + UUID.randomUUID() + "@test.local";
        register("First Tutor", firstEmail, "Secret123", "01711000096", Role.TUTOR);
        register("Second Tutor", secondEmail, "Secret123", "01711000097", Role.TUTOR);
        User first = users.findByEmailIgnoreCase(firstEmail).orElseThrow();
        User second = users.findByEmailIgnoreCase(secondEmail).orElseThrow();
        Application beforeMidnight = applications.saveAndFlush(new Application(post, first, null, 50));
        Application afterMidnight = applications.saveAndFlush(new Application(post, second, null, 50));
        ZoneId dhaka = ZoneId.of("Asia/Dhaka");
        LocalDate today = LocalDate.now(dhaka);
        Instant midnight = today.atStartOfDay(dhaka).toInstant();
        jdbc.update("update applications set created_at = ? where id = ?",
                Timestamp.from(midnight.minusSeconds(60)), beforeMidnight.getId());
        jdbc.update("update applications set created_at = ? where id = ?",
                Timestamp.from(midnight.plusSeconds(60)), afterMidnight.getId());

        var after = json(call(HttpMethod.GET, "/api/admin/stats", admin, null)
                .andExpect(status().isOk()).andReturn());
        assertThat(after.get("applicationsPerDay").get(12).get("date").asText())
                .isEqualTo(today.minusDays(1).toString());
        assertThat(after.get("applicationsPerDay").get(13).get("date").asText())
                .isEqualTo(today.toString());
        assertThat(after.get("applicationsPerDay").get(12).get("count").asLong())
                .isEqualTo(before.get("applicationsPerDay").get(12).get("count").asLong() + 1);
        assertThat(after.get("applicationsPerDay").get(13).get("count").asLong())
                .isEqualTo(before.get("applicationsPerDay").get(13).get("count").asLong() + 1);
    }
}
