package com.tutorbridge.notification;

import com.tutorbridge.common.event.DomainEvents.ApplicationStatusChanged;
import com.tutorbridge.common.event.DomainEvents.ApplicationSubmitted;
import com.tutorbridge.common.event.DomainEvents.DemoCancelled;
import com.tutorbridge.common.event.DomainEvents.DemoRescheduled;
import com.tutorbridge.common.event.DomainEvents.DemoScheduled;
import com.tutorbridge.common.event.DomainEvents.PostFilled;
import com.tutorbridge.common.event.DomainEvents.PostPublished;
import com.tutorbridge.user.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Component;

/**
 * Why this pattern (Factory): Event-to-notification formatting belongs in one place, rather
 * than in post, application, or demo services. The services publish domain facts without knowing
 * recipients, copy, or links; adding a future event only extends this factory and its listener.
 * This factory constructs notifications but never persists them.
 */
@Component
public class NotificationFactory {

    private final UserRepository users;
    private final DateTimeFormatter dateTime;

    public NotificationFactory(UserRepository users, Clock clock) {
        this.users = users;
        this.dateTime = DateTimeFormatter.ofPattern("d MMM yyyy, h:mm a", Locale.ENGLISH)
                .withZone(clock.getZone());
    }

    public List<Notification> create(Object event) {
        return switch (event) {
            case null -> List.of();
            case PostPublished e -> e.matchedTutorIds().stream().distinct()
                    .map(id -> notification(id, "POST_MATCH",
                            "New tuition that matches your profile: “" + e.postTitle() + "”", "#recommended"))
                    .toList();
            case ApplicationSubmitted e -> List.of(notification(e.guardianId(), "APPLICATION_SUBMITTED",
                    e.tutorName() + " applied to “" + e.postTitle() + "”", postLink(e.postId())));
            case ApplicationStatusChanged e -> statusChanged(e);
            case DemoScheduled e -> List.of(notification(e.tutorId(), "DEMO_SCHEDULED",
                    "Demo for “" + e.postTitle() + "” scheduled on " + at(e.scheduledAt()), "#applications"));
            case DemoRescheduled e -> List.of(notification(e.tutorId(), "DEMO_RESCHEDULED",
                    "Demo for “" + e.postTitle() + "” rescheduled to " + at(e.newScheduledAt()), "#applications"));
            case DemoCancelled e -> List.of(notification(e.tutorId(), "DEMO_CANCELLED",
                    "Demo for “" + e.postTitle() + "” on " + at(e.scheduledAt()) + " was cancelled",
                    "#applications"));
            case PostFilled e -> e.rejectedTutorIds().stream().distinct()
                    .map(id -> notification(id, "POST_FILLED",
                            "“" + e.postTitle() + "” has been filled by another tutor", "#applications"))
                    .toList();
            default -> List.of();
        };
    }

    private List<Notification> statusChanged(ApplicationStatusChanged event) {
        return switch (event.toStatus()) {
            case "SHORTLISTED" -> List.of(notification(event.tutorId(), "APPLICATION_SHORTLISTED",
                    "You were shortlisted for “" + event.postTitle() + "”", "#applications"));
            case "REJECTED" -> List.of(notification(event.tutorId(), "APPLICATION_REJECTED",
                    "You were not selected for “" + event.postTitle() + "”", "#applications"));
            case "ACCEPTED" -> List.of(notification(event.tutorId(), "APPLICATION_ACCEPTED",
                    "You were accepted for “" + event.postTitle() + "”", "#applications"));
            case "WITHDRAWN" -> List.of(notification(event.guardianId(), "APPLICATION_WITHDRAWN",
                    event.tutorName() + " withdrew their application to “" + event.postTitle() + "”",
                    postLink(event.postId())));
            default -> List.of();
        };
    }

    private Notification notification(Long recipientId, String type, String message, String link) {
        return new Notification(users.getReferenceById(recipientId), type, truncate(message), link);
    }

    private String at(Instant instant) {
        return dateTime.format(instant) + " (Asia/Dhaka)";
    }

    private static String postLink(Long postId) {
        return "#post/" + postId;
    }

    private static String truncate(String message) {
        if (message.length() <= 300) {
            return message;
        }
        int end = Character.isHighSurrogate(message.charAt(299)) ? 299 : 300;
        return message.substring(0, end);
    }
}
