package com.tutorbridge.notification;

import com.tutorbridge.common.event.DomainEvents.ApplicationStatusChanged;
import com.tutorbridge.common.event.DomainEvents.ApplicationSubmitted;
import com.tutorbridge.common.event.DomainEvents.DemoCancelled;
import com.tutorbridge.common.event.DomainEvents.DemoRescheduled;
import com.tutorbridge.common.event.DomainEvents.DemoScheduled;
import com.tutorbridge.common.event.DomainEvents.PostFilled;
import com.tutorbridge.common.event.DomainEvents.PostPublished;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Why this pattern (Observer): Business services publish immutable facts and this listener
 * independently persists their notifications after the original transaction commits. A separate
 * transaction prevents rolled-back business work from producing visible notifications.
 */
@Component
public class NotificationListener {

    private final NotificationFactory factory;
    private final NotificationRepository notifications;

    public NotificationListener(NotificationFactory factory, NotificationRepository notifications) {
        this.factory = factory;
        this.notifications = notifications;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onPostPublished(PostPublished event) { persist(event); }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onApplicationSubmitted(ApplicationSubmitted event) { persist(event); }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onApplicationStatusChanged(ApplicationStatusChanged event) { persist(event); }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onDemoScheduled(DemoScheduled event) { persist(event); }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onDemoRescheduled(DemoRescheduled event) { persist(event); }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onDemoCancelled(DemoCancelled event) { persist(event); }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onPostFilled(PostFilled event) { persist(event); }

    private void persist(Object event) {
        notifications.saveAll(factory.create(event));
    }
}
