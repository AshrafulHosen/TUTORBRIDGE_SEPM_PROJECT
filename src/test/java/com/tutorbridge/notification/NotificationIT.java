package com.tutorbridge.notification;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.tutorbridge.support.IntegrationTest;
import com.tutorbridge.common.event.DomainEvents.ApplicationSubmitted;
import com.tutorbridge.user.Role;
import com.tutorbridge.user.User;
import com.tutorbridge.user.UserRepository;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.support.TransactionTemplate;

class NotificationIT extends IntegrationTest {
    @Autowired UserRepository users;
    @Autowired NotificationRepository notifications;
    @Autowired ApplicationEventPublisher events;
    @Autowired TransactionTemplate transactions;

    @Test
    void latestThirtyAndUnreadCountAreRecipientScoped() throws Exception {
        String ownerEmail = "notifications-owner-" + UUID.randomUUID() + "@test.local";
        String otherEmail = "notifications-other-" + UUID.randomUUID() + "@test.local";
        String ownerToken = register("Owner", ownerEmail, "Secret123", "01711000141", Role.GUARDIAN);
        String otherToken = register("Other", otherEmail, "Secret123", "01711000142", Role.GUARDIAN);
        User owner = users.findByEmailIgnoreCase(ownerEmail).orElseThrow();
        User other = users.findByEmailIgnoreCase(otherEmail).orElseThrow();
        for (int i = 0; i < 32; i++) {
            notifications.save(new Notification(owner, "TEST", "Message " + i, "#post/1"));
        }
        notifications.save(new Notification(other, "TEST", "Private message", "#post/2"));

        call(HttpMethod.GET, "/api/notifications", ownerToken, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(32))
                .andExpect(jsonPath("$.items.length()").value(30));
        call(HttpMethod.GET, "/api/notifications", otherToken, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(1))
                .andExpect(jsonPath("$.items[0].message").value("Private message"));
        call(HttpMethod.GET, "/api/notifications", null, null)
                .andExpect(status().isUnauthorized());

        call(HttpMethod.POST, "/api/notifications/read-all", ownerToken, null)
                .andExpect(status().isNoContent());
        call(HttpMethod.GET, "/api/notifications", ownerToken, null)
                .andExpect(jsonPath("$.unreadCount").value(0));
        call(HttpMethod.GET, "/api/notifications", otherToken, null)
                .andExpect(jsonPath("$.unreadCount").value(1));
    }

    @Test
    void rolledBackDomainEventCreatesNoNotificationButCommittedEventDoes() throws Exception {
        String email = "event-recipient-" + UUID.randomUUID() + "@test.local";
        String token = register("Event Guardian", email, "Secret123", "01711000143", Role.GUARDIAN);
        Long recipientId = users.findByEmailIgnoreCase(email).orElseThrow().getId();
        ApplicationSubmitted event = new ApplicationSubmitted(1L, 1L, "Math", recipientId,
                2L, "Tutor", 80);

        transactions.executeWithoutResult(status -> {
            events.publishEvent(event);
            status.setRollbackOnly();
        });
        call(HttpMethod.GET, "/api/notifications", token, null)
                .andExpect(jsonPath("$.unreadCount").value(0));

        transactions.executeWithoutResult(status -> events.publishEvent(event));
        call(HttpMethod.GET, "/api/notifications", token, null)
                .andExpect(jsonPath("$.unreadCount").value(1))
                .andExpect(jsonPath("$.items[0].type").value("APPLICATION_SUBMITTED"));
    }
}
