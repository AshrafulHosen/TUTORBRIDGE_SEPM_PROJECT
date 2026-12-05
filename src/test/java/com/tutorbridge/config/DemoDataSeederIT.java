package com.tutorbridge.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.tutorbridge.application.ApplicationRepository;
import com.tutorbridge.application.ApplicationStatus;
import com.tutorbridge.demo.DemoSessionRepository;
import com.tutorbridge.review.ReviewRepository;
import com.tutorbridge.tuition.PostStatus;
import com.tutorbridge.tuition.TuitionPostRepository;
import com.tutorbridge.user.Role;
import com.tutorbridge.user.TutorProfileRepository;
import com.tutorbridge.user.UserRepository;
import com.tutorbridge.user.UserStatus;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@ActiveProfiles({"test", "demo"})
@Testcontainers
class DemoDataSeederIT {
    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired private DemoDataSeeder seeder;
    @Autowired private UserRepository users;
    @Autowired private TutorProfileRepository tutors;
    @Autowired private TuitionPostRepository posts;
    @Autowired private ApplicationRepository applications;
    @Autowired private DemoSessionRepository demos;
    @Autowired private ReviewRepository reviews;
    @Autowired private PasswordEncoder encoder;
    @Autowired private Clock clock;

    @Test
    @Transactional
    void demoProfileSeedsConsistentHistoricalDataOnce() {
        assertThat(users.countByRole(Role.GUARDIAN)).isEqualTo(5);
        assertThat(users.countByRole(Role.TUTOR)).isEqualTo(16);
        assertThat(posts.count()).isEqualTo(10);
        assertThat(posts.findAll()).allSatisfy(post ->
            assertThat(post.getTitle()).startsWith(post.getClassLevel() + " "));
        assertThat(applications.count()).isEqualTo(14);
        assertThat(demos.count()).isEqualTo(1);
        assertThat(reviews.count()).isEqualTo(1);
        for (PostStatus status : PostStatus.values()) assertThat(posts.countByStatus(status)).isPositive();
        assertThat(applications.findAll().stream().map(a -> a.getStatus()).collect(Collectors.toSet()))
            .containsAll(Set.of(ApplicationStatus.values()));
        assertThat(demos.findAll().getFirst().getApplication().getStatus()).isEqualTo(ApplicationStatus.DEMO_SCHEDULED);
        var review = reviews.findAll().getFirst();
        assertThat(review.getPost().getStatus()).isEqualTo(PostStatus.FILLED);
        assertThat(applications.findByPostIdAndStatus(review.getPost().getId(), ApplicationStatus.ACCEPTED))
            .hasValueSatisfying(accepted -> assertThat(accepted.getTutor().getId()).isEqualTo(review.getTutor().getId()));
        assertThat(tutors.findByUserId(review.getTutor().getId())).hasValueSatisfying(profile -> {
            assertThat(profile.getRatingCount()).isEqualTo(1);
            assertThat(profile.getRatingAvg()).isEqualTo(5.0);
        });
        var spam = users.findByEmailIgnoreCase("demo.spam@tutorbridge.example").orElseThrow();
        assertThat(spam.getStatus()).isEqualTo(UserStatus.SUSPENDED);
        assertThat(encoder.matches("Demo12345", spam.getPasswordHash())).isTrue();
        assertThat(spam.getPasswordHash()).isNotEqualTo("Demo12345");
        assertThat(applications.findAll().stream().map(a -> a.getCreatedAt().truncatedTo(ChronoUnit.DAYS)).distinct().count())
            .isGreaterThanOrEqualTo(8);
        assertThat(applications.findAll()).allSatisfy(a -> assertThat(a.getCreatedAt()).isBeforeOrEqualTo(clock.instant()));

        seeder.run(null);
        assertThat(users.countByRole(Role.GUARDIAN)).isEqualTo(5);
        assertThat(applications.count()).isEqualTo(14);
        assertThat(reviews.count()).isEqualTo(1);
    }
}
