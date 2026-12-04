package com.tutorbridge.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;

import com.tutorbridge.common.event.DomainEvents.ApplicationStatusChanged;
import com.tutorbridge.common.event.DomainEvents.ApplicationSubmitted;
import com.tutorbridge.common.event.DomainEvents.DemoCancelled;
import com.tutorbridge.common.event.DomainEvents.DemoRescheduled;
import com.tutorbridge.common.event.DomainEvents.DemoScheduled;
import com.tutorbridge.common.event.DomainEvents.PostFilled;
import com.tutorbridge.common.event.DomainEvents.PostPublished;
import com.tutorbridge.support.Fixtures;
import com.tutorbridge.user.Role;
import com.tutorbridge.user.User;
import com.tutorbridge.user.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class NotificationFactoryTest {
    private static final Instant AT = Instant.parse("2026-12-04T06:00:00Z");

    @Mock UserRepository users;
    private NotificationFactory factory;

    @BeforeEach
    void setUp() {
        factory = new NotificationFactory(users, Clock.fixed(AT, ZoneId.of("Asia/Dhaka")));
    }

    @Test
    void postPublishedNotifiesEveryMatchedTutorWithoutRecomputingMatches() {
        recipients();
        var result = factory.create(new PostPublished(10L, "Mathematics", 1L, List.of(2L, 3L)));
        assertThat(result).extracting(n -> n.getRecipient().getId()).containsExactly(2L, 3L);
        assertThat(result).extracting(Notification::getType).containsOnly("POST_MATCH");
        assertThat(result).extracting(Notification::getMessage)
                .containsOnly("New tuition that matches your profile: “Mathematics”");
        assertThat(result).extracting(Notification::getLink).containsOnly("#recommended");
    }

    @Test
    void submittedApplicationGoesToGuardian() {
        recipients();
        Notification n = single(new ApplicationSubmitted(20L, 10L, "Math", 1L, 2L, "Tutor", 90));
        assertThat(n.getRecipient().getId()).isEqualTo(1L);
        assertThat(n.getType()).isEqualTo("APPLICATION_SUBMITTED");
        assertThat(n.getMessage()).isEqualTo("Tutor applied to “Math”");
        assertThat(n.getLink()).isEqualTo("#post/10");
    }

    @Test
    void shortlistedTutorReceivesApplicationLink() {
        assertStatus("SHORTLISTED", "APPLICATION_SHORTLISTED", "You were shortlisted for “Math”");
    }

    @Test
    void rejectedTutorReceivesApplicationLink() {
        assertStatus("REJECTED", "APPLICATION_REJECTED", "You were not selected for “Math”");
    }

    @Test
    void acceptedTutorReceivesApplicationLink() {
        assertStatus("ACCEPTED", "APPLICATION_ACCEPTED", "You were accepted for “Math”");
    }

    @Test
    void withdrawnApplicationNotifiesGuardianWithPostLink() {
        recipients();
        Notification n = single(status("WITHDRAWN"));
        assertThat(n.getRecipient().getId()).isEqualTo(1L);
        assertThat(n.getType()).isEqualTo("APPLICATION_WITHDRAWN");
        assertThat(n.getMessage()).isEqualTo("Tutor withdrew their application to “Math”");
        assertThat(n.getLink()).isEqualTo("#post/10");
    }

    @Test
    void demoStatusChangeDoesNotDuplicateDemoNotification() {
        assertThat(factory.create(status("DEMO_SCHEDULED"))).isEmpty();
    }

    @Test
    void scheduledDemoUsesDhakaTimeAndTutorApplicationLink() {
        recipients();
        Notification n = single(new DemoScheduled(30L, 20L, 10L, "Math", 1L, 2L, AT,
                "ONLINE", "Meeting"));
        assertThat(n.getRecipient().getId()).isEqualTo(2L);
        assertThat(n.getType()).isEqualTo("DEMO_SCHEDULED");
        assertThat(n.getMessage()).contains("4 Dec 2026, 12:00 PM (Asia/Dhaka)");
        assertThat(n.getLink()).isEqualTo("#applications");
    }

    @Test
    void rescheduledDemoUsesNewDhakaTime() {
        recipients();
        Notification n = single(new DemoRescheduled(30L, 20L, 10L, "Math", 1L, 2L,
                AT, AT.plusSeconds(3600), "ONLINE", "Meeting"));
        assertThat(n.getRecipient().getId()).isEqualTo(2L);
        assertThat(n.getType()).isEqualTo("DEMO_RESCHEDULED");
        assertThat(n.getMessage()).contains("4 Dec 2026, 1:00 PM (Asia/Dhaka)");
        assertThat(n.getLink()).isEqualTo("#applications");
    }

    @Test
    void cancelledDemoIncludesOriginalDhakaTime() {
        recipients();
        Notification n = single(new DemoCancelled(30L, 20L, 10L, "Math", 1L, 2L, AT));
        assertThat(n.getRecipient().getId()).isEqualTo(2L);
        assertThat(n.getType()).isEqualTo("DEMO_CANCELLED");
        assertThat(n.getMessage()).contains("4 Dec 2026, 12:00 PM (Asia/Dhaka)", "cancelled");
        assertThat(n.getLink()).isEqualTo("#applications");
    }

    @Test
    void postFilledNotifiesEveryRejectedTutor() {
        recipients();
        var result = factory.create(new PostFilled(10L, "Math", 1L, 2L, List.of(3L, 4L)));
        assertThat(result).extracting(n -> n.getRecipient().getId()).containsExactly(3L, 4L);
        assertThat(result).extracting(Notification::getType).containsOnly("POST_FILLED");
        assertThat(result).extracting(Notification::getMessage)
                .containsOnly("“Math” has been filled by another tutor");
        assertThat(result).extracting(Notification::getLink).containsOnly("#applications");
    }

    @Test
    void emptyRecipientsAndUnrelatedEventsProduceNoNotifications() {
        assertThat(factory.create(new PostPublished(10L, "Math", 1L, List.of()))).isEmpty();
        assertThat(factory.create(new PostFilled(10L, "Math", 1L, 2L, List.of()))).isEmpty();
        assertThat(factory.create(new Object())).isEmpty();
        assertThat(factory.create(null)).isEmpty();
    }

    @Test
    void longMessagesAreSafelyLimitedToDatabaseColumn() {
        recipients();
        Notification n = single(new ApplicationSubmitted(20L, 10L, "x".repeat(500),
                1L, 2L, "Tutor", 90));
        assertThat(n.getMessage()).hasSize(300).startsWith("Tutor applied to “");
    }

    private void assertStatus(String status, String type, String message) {
        recipients();
        Notification n = single(status(status));
        assertThat(n.getRecipient().getId()).isEqualTo(2L);
        assertThat(n.getType()).isEqualTo(type);
        assertThat(n.getMessage()).isEqualTo(message);
        assertThat(n.getLink()).isEqualTo("#applications");
    }

    private static ApplicationStatusChanged status(String to) {
        return new ApplicationStatusChanged(20L, 10L, "Math", 1L, 2L, "Tutor", "APPLIED", to);
    }

    private Notification single(Object event) {
        return factory.create(event).getFirst();
    }

    private void recipients() {
        when(users.getReferenceById(anyLong())).thenAnswer(inv -> {
            Long id = inv.getArgument(0);
            return Fixtures.withId(new User("Recipient", "recipient@test.local", "hash", null,
                    Role.TUTOR), id);
        });
    }
}
