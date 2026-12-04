package com.tutorbridge.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.tutorbridge.application.ApplicationRepository;
import com.tutorbridge.common.ConflictException;
import com.tutorbridge.common.NotFoundException;
import com.tutorbridge.common.event.DomainEvents.AdminAction;
import com.tutorbridge.common.event.DomainEvents.UserSuspended;
import com.tutorbridge.support.Fixtures;
import com.tutorbridge.tuition.PostStatus;
import com.tutorbridge.tuition.TuitionPostRepository;
import com.tutorbridge.user.Role;
import com.tutorbridge.user.TutorProfile;
import com.tutorbridge.user.TutorProfileRepository;
import com.tutorbridge.user.User;
import com.tutorbridge.user.UserRepository;
import com.tutorbridge.user.UserStatus;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;

@ExtendWith(MockitoExtension.class)
class AdminServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-04T06:00:00Z");

    @Mock UserRepository users;
    @Mock TutorProfileRepository profiles;
    @Mock TuitionPostRepository posts;
    @Mock ApplicationRepository applications;
    @Mock AuditLogRepository audits;
    @Mock ApplicationEventPublisher events;

    private AdminService service;
    private User tutor;
    private User guardian;

    @BeforeEach
    void setUp() {
        service = new AdminService(users, profiles, posts, applications, audits, events,
                Clock.fixed(NOW, ZoneId.of("Asia/Dhaka")));
        tutor = Fixtures.tutorUser(2L, "Tutor", "tutor@test.local");
        guardian = Fixtures.guardian(3L, "Guardian", "guardian@test.local");
    }

    @Test
    void suspendingUserPublishesBothEventsWithCorrectPayload() {
        when(users.findById(2L)).thenReturn(Optional.of(tutor));
        TutorProfile profile = new TutorProfile(tutor);
        when(profiles.findByUserId(2L)).thenReturn(Optional.of(profile));

        var result = service.suspend(1L, 2L);

        assertThat(result.status()).isEqualTo(UserStatus.SUSPENDED);
        verify(users).save(tutor);
        verify(events).publishEvent(new UserSuspended(2L, "tutor@test.local", 1L));
        verify(events).publishEvent(new AdminAction(1L, "SUSPEND_USER", "USER", 2L,
                "User suspended", NOW));
    }

    @Test
    void administratorCannotBeSuspended() {
        User admin = Fixtures.withId(new User("Admin", "admin@test.local", "hash", null,
                Role.ADMIN), 4L);
        when(users.findById(4L)).thenReturn(Optional.of(admin));
        assertThatThrownBy(() -> service.suspend(1L, 4L)).isInstanceOf(ConflictException.class);
        verify(events, never()).publishEvent(any());
    }

    @Test
    void verifyingGuardianConflicts() {
        when(users.findById(3L)).thenReturn(Optional.of(guardian));
        assertThatThrownBy(() -> service.verifyTutor(1L, 3L)).isInstanceOf(ConflictException.class);
        verify(events, never()).publishEvent(any());
    }

    @Test
    void verifyingTutorChangesProfileAndPublishesAuditAction() {
        TutorProfile profile = new TutorProfile(tutor);
        when(users.findById(2L)).thenReturn(Optional.of(tutor));
        when(profiles.findByUserId(2L)).thenReturn(Optional.of(profile));

        var result = service.verifyTutor(1L, 2L);

        assertThat(result.verified()).isTrue();
        assertThat(profile.isVerified()).isTrue();
        verify(profiles).save(profile);
        verify(events).publishEvent(new AdminAction(1L, "VERIFY_TUTOR", "USER", 2L,
                "Tutor verified", NOW));
    }

    @Test
    void repeatedVerificationConflictsWithoutAudit() {
        TutorProfile profile = new TutorProfile(tutor);
        profile.setVerified(true);
        when(users.findById(2L)).thenReturn(Optional.of(tutor));
        when(profiles.findByUserId(2L)).thenReturn(Optional.of(profile));
        assertThatThrownBy(() -> service.verifyTutor(1L, 2L)).isInstanceOf(ConflictException.class);
        verify(events, never()).publishEvent(any());
    }

    @Test
    void restoringUserChangesStatusAndPublishesAction() {
        guardian.setStatus(UserStatus.SUSPENDED);
        when(users.findById(3L)).thenReturn(Optional.of(guardian));

        var result = service.restore(1L, 3L);

        assertThat(result.status()).isEqualTo(UserStatus.ACTIVE);
        verify(users).save(guardian);
        verify(events).publishEvent(new AdminAction(1L, "RESTORE_USER", "USER", 3L,
                "User restored", NOW));
    }

    @Test
    void missingUserProducesNotFound() {
        when(users.findById(999L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.verifyTutor(1L, 999L)).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> service.suspend(1L, 999L)).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> service.restore(1L, 999L)).isInstanceOf(NotFoundException.class);
        verify(events, never()).publishEvent(any());
    }

    @Test
    void statsZeroFillExactlyFourteenDhakaDatesAndCalculateFillRate() {
        when(posts.countByStatus(any(PostStatus.class))).thenAnswer(inv -> switch ((PostStatus) inv.getArgument(0)) {
            case OPEN -> 6L;
            case FILLED -> 2L;
            default -> 0L;
        });
        LocalDate today = LocalDate.of(2026, 12, 4);
        when(applications.countByDhakaDay(any(), any()))
                .thenReturn(List.<Object[]>of(new Object[]{today.minusDays(1), 3L}));
        when(profiles.countByVerifiedFalseAndUserStatus(UserStatus.ACTIVE)).thenReturn(4L);

        var result = service.stats();

        assertThat(result.applicationsPerDay()).hasSize(14);
        assertThat(result.applicationsPerDay().getFirst().date()).isEqualTo(today.minusDays(13));
        assertThat(result.applicationsPerDay().getLast().date()).isEqualTo(today);
        assertThat(result.applicationsPerDay().get(12).count()).isEqualTo(3);
        assertThat(result.applicationsPerDay().get(0).count()).isZero();
        assertThat(result.fillRate()).isEqualTo(25.0);
        assertThat(result.pendingTutorVerifications()).isEqualTo(4L);
        verify(applications).countByDhakaDay(
                today.minusDays(13).atStartOfDay(ZoneId.of("Asia/Dhaka")).toInstant(),
                today.plusDays(1).atStartOfDay(ZoneId.of("Asia/Dhaka")).toInstant());
    }

    @Test
    void emptyStatisticsAvoidDivisionByZero() {
        when(applications.countByDhakaDay(any(), any())).thenReturn(List.of());
        var result = service.stats();
        assertThat(result.fillRate()).isZero();
        assertThat(result.applicationsPerDay()).allMatch(day -> day.count() == 0);
    }

    @Test
    void pendingUserListIncludesVerificationWithoutSecrets() {
        when(users.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(tutor), PageRequest.of(0, 20), 1));
        when(profiles.findVerificationByUserIds(List.of(2L)))
                .thenReturn(List.<Object[]>of(new Object[]{2L, false}));

        var result = service.listUsers("tutor", Role.TUTOR, true, PageRequest.of(0, 20));

        assertThat(result.getContent()).hasSize(1);
        assertThat(result.getContent().getFirst().verified()).isFalse();
        assertThat(result.getContent().getFirst().email()).isEqualTo("tutor@test.local");
        verify(users).findAll(any(Specification.class), any(Pageable.class));
    }
}
