package com.tutorbridge.demo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.tutorbridge.application.Application;
import com.tutorbridge.application.ApplicationRepository;
import com.tutorbridge.application.ApplicationStatus;
import com.tutorbridge.catalog.Area;
import com.tutorbridge.common.BadRequestException;
import com.tutorbridge.common.ConflictException;
import com.tutorbridge.common.InvalidTransitionException;
import com.tutorbridge.common.NotFoundException;
import com.tutorbridge.common.event.DomainEvents.ApplicationStatusChanged;
import com.tutorbridge.common.event.DomainEvents.DemoCancelled;
import com.tutorbridge.common.event.DomainEvents.DemoRescheduled;
import com.tutorbridge.common.event.DomainEvents.DemoScheduled;
import com.tutorbridge.demo.dto.DemoDtos.DemoRequest;
import com.tutorbridge.support.Fixtures;
import com.tutorbridge.tuition.PostStatus;
import com.tutorbridge.tuition.TuitionPost;
import com.tutorbridge.tuition.TuitionPostRepository;
import com.tutorbridge.user.User;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

@ExtendWith(MockitoExtension.class)
class DemoServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-04T05:00:00Z");
    private static final Instant FUTURE = NOW.plusSeconds(86_400);

    @Mock DemoSessionRepository demos;
    @Mock ApplicationRepository applications;
    @Mock TuitionPostRepository posts;
    @Mock ApplicationEventPublisher events;

    private DemoService service;
    private TuitionPost post;
    private Application application;

    @BeforeEach
    void setUp() {
        service = new DemoService(demos, applications, posts, events, Clock.fixed(NOW, ZoneOffset.UTC));
        User guardian = Fixtures.guardian(1L, "Guardian", "guardian@demo.test");
        User tutor = Fixtures.tutorUser(2L, "Tutor", "tutor@demo.test");
        post = Fixtures.post(10L, guardian, new Area("Nirala"), Set.of(), "Math tuition", "Class 8", "Bangla", 5000);
        post.setStatus(PostStatus.IN_REVIEW);
        application = Fixtures.withId(new Application(post, tutor, null, 80), 20L);
    }

    @Test
    void scheduleFromShortlistedChangesStateAndPublishesBothEventsWithCorrectData() {
        application.state().shortlist(application);
        stubApplicationForUpdate();
        when(demos.saveAndFlush(any(DemoSession.class)))
                .thenAnswer(inv -> Fixtures.withId(inv.getArgument(0), 30L));

        var result = service.schedule(1L, 20L, request(FUTURE));

        assertThat(application.getStatus()).isEqualTo(ApplicationStatus.DEMO_SCHEDULED);
        assertThat(result.guardianPhone()).isEqualTo(post.getGuardian().getPhone());
        assertThat(result.tutorPhone()).isEqualTo(application.getTutor().getPhone());
        assertThat(result.postTitle()).isEqualTo("Math tuition");
        ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
        verify(events, org.mockito.Mockito.times(2)).publishEvent(captor.capture());
        assertThat(captor.getAllValues().get(0)).isEqualTo(new ApplicationStatusChanged(
                20L, 10L, "Math tuition", 1L, 2L, "Tutor", "SHORTLISTED", "DEMO_SCHEDULED"));
        assertThat(captor.getAllValues().get(1)).isEqualTo(new DemoScheduled(
                30L, 20L, 10L, "Math tuition", 1L, 2L, FUTURE, "ONLINE", "Meet link"));
    }

    @Test
    void schedulingFromAppliedIsRejectedByTheStateObject() {
        stubApplicationForUpdate();
        assertThatThrownBy(() -> service.schedule(1L, 20L, request(FUTURE)))
                .isInstanceOf(InvalidTransitionException.class);
        assertThat(application.getStatus()).isEqualTo(ApplicationStatus.APPLIED);
        verify(demos, never()).saveAndFlush(any());
    }

    @Test
    void duplicateDemoIsRejectedEvenWhenApplicationWasPreviouslyScheduled() {
        application.state().shortlist(application);
        stubApplicationForUpdate();
        when(demos.existsByApplicationId(20L)).thenReturn(true);
        assertThatThrownBy(() -> service.schedule(1L, 20L, request(FUTURE)))
                .isInstanceOf(ConflictException.class).hasMessageContaining("already scheduled");
        assertThat(application.getStatus()).isEqualTo(ApplicationStatus.SHORTLISTED);
    }

    @Test
    void anotherGuardianCannotSchedule() {
        stubApplicationForUpdate();
        assertThatThrownBy(() -> service.schedule(99L, 20L, request(FUTURE)))
                .isInstanceOf(NotFoundException.class);
        verifyNoInteractions(events);
    }

    @Test
    void pastScheduleIsRejectedBeforeAnyWrite() {
        assertThatThrownBy(() -> service.schedule(1L, 20L, request(NOW.minusSeconds(1))))
                .isInstanceOf(BadRequestException.class);
        verifyNoInteractions(applications, posts, demos, events);
    }

    @Test
    void rescheduleChangesTimeAndPublishesOldAndNewTime() {
        DemoSession demo = scheduledDemo();
        stubDemoForUpdate(demo);
        when(demos.save(demo)).thenReturn(demo);
        Instant newTime = FUTURE.plusSeconds(3600);

        service.reschedule(1L, 30L, new DemoRequest(newTime, DemoMode.IN_PERSON, "School", "New notes"));

        assertThat(demo.getScheduledAt()).isEqualTo(newTime);
        assertThat(demo.getMode()).isEqualTo(DemoMode.IN_PERSON);
        verify(events).publishEvent(new DemoRescheduled(
                30L, 20L, 10L, "Math tuition", 1L, 2L, FUTURE, newTime, "IN_PERSON", "School"));
    }

    @Test
    void rescheduleIntoPastIsRejected() {
        assertThatThrownBy(() -> service.reschedule(1L, 30L, request(NOW)))
                .isInstanceOf(BadRequestException.class);
        verifyNoInteractions(demos, events);
    }

    @Test
    void tutorCannotRescheduleGuardianOwnedDemo() {
        DemoSession demo = scheduledDemo();
        stubDemoForUpdate(demo);
        assertThatThrownBy(() -> service.reschedule(2L, 30L, request(FUTURE.plusSeconds(1))))
                .isInstanceOf(NotFoundException.class);
        verify(events, never()).publishEvent(any());
    }

    @Test
    void cancelReturnsToShortlistedDeletesDemoAndPublishesEvents() {
        DemoSession demo = scheduledDemo();
        stubDemoForUpdate(demo);

        service.cancel(1L, 30L);

        assertThat(application.getStatus()).isEqualTo(ApplicationStatus.SHORTLISTED);
        verify(demos).delete(demo);
        verify(events).publishEvent(new DemoCancelled(30L, 20L, 10L, "Math tuition", 1L, 2L, FUTURE));
        verify(events).publishEvent(new ApplicationStatusChanged(
                20L, 10L, "Math tuition", 1L, 2L, "Tutor", "DEMO_SCHEDULED", "SHORTLISTED"));
    }

    @Test
    void participantCanReadButStrangerCannotSeeDetailsOrPhones() {
        DemoSession demo = scheduledDemo();
        when(demos.findById(30L)).thenReturn(Optional.of(demo));
        assertThat(service.get(2L, 30L).tutorPhone()).isEqualTo(application.getTutor().getPhone());
        assertThatThrownBy(() -> service.get(99L, 30L)).isInstanceOf(NotFoundException.class);
    }

    @Test
    void mineUsesAuthenticatedUserAsBothParticipantFilters() {
        DemoSession demo = scheduledDemo();
        when(demos.findByApplicationPostGuardianIdOrApplicationTutorIdOrderByScheduledAtAsc(2L, 2L))
                .thenReturn(List.of(demo));
        assertThat(service.mine(2L)).extracting("id").containsExactly(30L);
    }

    private DemoSession scheduledDemo() {
        application.state().shortlist(application);
        application.state().scheduleDemo(application);
        return Fixtures.withId(new DemoSession(application, FUTURE, DemoMode.ONLINE, "Meet link", null), 30L);
    }

    private void stubApplicationForUpdate() {
        when(applications.findPostIdByApplicationId(20L)).thenReturn(Optional.of(10L));
        when(posts.findByIdForUpdate(10L)).thenReturn(Optional.of(post));
        when(applications.findById(20L)).thenReturn(Optional.of(application));
    }

    private void stubDemoForUpdate(DemoSession demo) {
        when(demos.findApplicationIdByDemoId(30L)).thenReturn(Optional.of(20L));
        stubApplicationForUpdate();
        when(demos.findById(30L)).thenReturn(Optional.of(demo));
    }

    private static DemoRequest request(Instant at) {
        return new DemoRequest(at, DemoMode.ONLINE, "Meet link", null);
    }
}
