package com.tutorbridge.monitoring;

import com.tutorbridge.common.event.DomainEvents.ApplicationStatusChanged;
import com.tutorbridge.common.event.DomainEvents.ApplicationSubmitted;
import com.tutorbridge.common.event.DomainEvents.PostPublished;
import com.tutorbridge.tuition.PostStatus;
import com.tutorbridge.tuition.TuitionPostRepository;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Counts committed business events without coupling domain services to the monitoring backend.
 * The open-post gauge queries the database at scrape time, so it reflects current state.
 */
@Component
public class BusinessMetrics {

    private final TuitionPostRepository posts;
    private final Counter postsCreated;
    private final Counter applicationsSubmitted;
    private final Counter applicationsAccepted;
    private final Counter loginsSucceeded;
    private final Counter loginsFailed;

    public BusinessMetrics(MeterRegistry registry, TuitionPostRepository posts) {
        this.posts = posts;
        postsCreated = registry.counter("tutorbridge.posts.created");
        applicationsSubmitted = registry.counter("tutorbridge.applications.submitted");
        applicationsAccepted = registry.counter("tutorbridge.applications.accepted");
        loginsSucceeded = registry.counter("tutorbridge.logins", "result", "success");
        loginsFailed = registry.counter("tutorbridge.logins", "result", "failure");
        Gauge.builder("tutorbridge.posts.open", this, metrics -> metrics.posts.countByStatus(PostStatus.OPEN))
                .description("Current number of open tuition posts")
                .register(registry);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onPostPublished(PostPublished event) {
        postsCreated.increment();
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onApplicationSubmitted(ApplicationSubmitted event) {
        applicationsSubmitted.increment();
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onApplicationStatusChanged(ApplicationStatusChanged event) {
        if ("ACCEPTED".equals(event.toStatus())) {
            applicationsAccepted.increment();
        }
    }

    public void loginSucceeded() {
        loginsSucceeded.increment();
    }

    public void loginFailed() {
        loginsFailed.increment();
    }
}
