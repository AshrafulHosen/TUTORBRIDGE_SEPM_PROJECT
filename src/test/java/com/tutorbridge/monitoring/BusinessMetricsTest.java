package com.tutorbridge.monitoring;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.tutorbridge.common.event.DomainEvents.ApplicationStatusChanged;
import com.tutorbridge.common.event.DomainEvents.ApplicationSubmitted;
import com.tutorbridge.common.event.DomainEvents.PostPublished;
import com.tutorbridge.tuition.PostStatus;
import com.tutorbridge.tuition.TuitionPostRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

class BusinessMetricsTest {

    @Test
    void registersStableMetersAndCountsOnlyAcceptedTransitions() {
        TuitionPostRepository posts = Mockito.mock(TuitionPostRepository.class);
        when(posts.countByStatus(PostStatus.OPEN)).thenReturn(3L);
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        BusinessMetrics metrics = new BusinessMetrics(registry, posts);
        metrics.onPostPublished(new PostPublished(1L, "Math", 2L, List.of()));
        metrics.onApplicationSubmitted(new ApplicationSubmitted(3L, 1L, "Math", 2L, 4L, "Tutor", 90));
        metrics.onApplicationStatusChanged(status("SHORTLISTED"));
        metrics.onApplicationStatusChanged(status("ACCEPTED"));
        metrics.loginSucceeded();
        metrics.loginFailed();

        assertThat(registry.get("tutorbridge.posts.created").counter().count()).isEqualTo(1);
        assertThat(registry.get("tutorbridge.applications.submitted").counter().count()).isEqualTo(1);
        assertThat(registry.get("tutorbridge.applications.accepted").counter().count()).isEqualTo(1);
        assertThat(registry.get("tutorbridge.logins").tag("result", "success").counter().count()).isEqualTo(1);
        assertThat(registry.get("tutorbridge.logins").tag("result", "failure").counter().count()).isEqualTo(1);
        assertThat(registry.get("tutorbridge.posts.open").gauge().value()).isEqualTo(3);
        when(posts.countByStatus(PostStatus.OPEN)).thenReturn(2L);
        assertThat(registry.get("tutorbridge.posts.open").gauge().value()).isEqualTo(2);
        registry.close();
    }

    private static ApplicationStatusChanged status(String to) {
        return new ApplicationStatusChanged(3L, 1L, "Math", 2L, 4L, "Tutor", "APPLIED", to);
    }
}
