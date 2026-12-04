package com.tutorbridge.notification;

import com.tutorbridge.notification.dto.NotificationDtos.NotificationItem;
import com.tutorbridge.notification.dto.NotificationDtos.NotificationList;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Provides recipient-scoped notification queries and bulk read acknowledgement. */
@Service
public class NotificationService {
    private final NotificationRepository notifications;

    public NotificationService(NotificationRepository notifications) {
        this.notifications = notifications;
    }

    @Transactional(readOnly = true)
    public NotificationList mine(Long recipientId) {
        var items = notifications.findTop30ByRecipientIdOrderByCreatedAtDesc(recipientId).stream()
                .map(n -> new NotificationItem(n.getId(), n.getType(), n.getMessage(), n.getLink(),
                        n.getCreatedAt(), n.isRead()))
                .toList();
        return new NotificationList(notifications.countByRecipientIdAndReadFalse(recipientId), items);
    }

    @Transactional
    public void markAllRead(Long recipientId) {
        notifications.markAllReadByRecipientId(recipientId);
    }
}
