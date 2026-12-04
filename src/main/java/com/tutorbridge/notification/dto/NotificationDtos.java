package com.tutorbridge.notification.dto;

import java.time.Instant;
import java.util.List;

/** Participant-safe notification responses. */
public final class NotificationDtos {
    private NotificationDtos() { }

    public record NotificationItem(Long id, String type, String message, String link,
            Instant createdAt, boolean read) { }

    public record NotificationList(long unreadCount, List<NotificationItem> items) { }
}
