package com.tutorbridge.demo;

import com.tutorbridge.application.Application;
import com.tutorbridge.application.ApplicationRepository;
import com.tutorbridge.application.ApplicationStatus;
import com.tutorbridge.common.BadRequestException;
import com.tutorbridge.common.ConflictException;
import com.tutorbridge.common.NotFoundException;
import com.tutorbridge.common.event.DomainEvents.ApplicationStatusChanged;
import com.tutorbridge.common.event.DomainEvents.DemoCancelled;
import com.tutorbridge.common.event.DomainEvents.DemoRescheduled;
import com.tutorbridge.common.event.DomainEvents.DemoScheduled;
import com.tutorbridge.demo.dto.DemoDtos.DemoRequest;
import com.tutorbridge.demo.dto.DemoDtos.DemoResponse;
import com.tutorbridge.tuition.PostStatus;
import com.tutorbridge.tuition.TuitionPost;
import com.tutorbridge.tuition.TuitionPostRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Manages participant-only demos and coordinates their application State transitions. */
@Service
public class DemoService {

    private final DemoSessionRepository demoRepository;
    private final ApplicationRepository applicationRepository;
    private final TuitionPostRepository postRepository;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public DemoService(
            DemoSessionRepository demoRepository,
            ApplicationRepository applicationRepository,
            TuitionPostRepository postRepository,
            ApplicationEventPublisher events,
            Clock clock) {
        this.demoRepository = demoRepository;
        this.applicationRepository = applicationRepository;
        this.postRepository = postRepository;
        this.events = events;
        this.clock = clock;
    }

    @Transactional
    public DemoResponse schedule(Long guardianId, Long applicationId, DemoRequest request) {
        validateRequest(request);
        Application application = applicationForUpdate(applicationId);
        requireGuardian(guardianId, application);
        requireMutablePost(application.getPost());
        if (demoRepository.existsByApplicationId(applicationId)) {
            throw new ConflictException("A demo is already scheduled for this application.");
        }

        ApplicationStatus from = application.getStatus();
        application.state().scheduleDemo(application);
        DemoSession demo = demoRepository.saveAndFlush(new DemoSession(
                application, request.scheduledAt(), request.mode(), request.location().trim(), trim(request.notes())));
        applicationRepository.save(application);
        publishStatusChange(application, from);
        TuitionPost post = application.getPost();
        events.publishEvent(new DemoScheduled(
                demo.getId(), applicationId, post.getId(), post.getTitle(), guardianId,
                application.getTutor().getId(), demo.getScheduledAt(), demo.getMode().name(), demo.getLocation()));
        return response(demo);
    }

    @Transactional(readOnly = true)
    public List<DemoResponse> mine(Long userId) {
        return demoRepository.findByApplicationPostGuardianIdOrApplicationTutorIdOrderByScheduledAtAsc(userId, userId)
                .stream().map(DemoService::response).toList();
    }

    @Transactional(readOnly = true)
    public DemoResponse get(Long userId, Long demoId) {
        DemoSession demo = demoRepository.findById(demoId)
                .orElseThrow(() -> new NotFoundException("Demo not found."));
        Application application = demo.getApplication();
        if (!application.getPost().getGuardian().getId().equals(userId)
                && !application.getTutor().getId().equals(userId)) {
            throw new NotFoundException("Demo not found.");
        }
        return response(demo);
    }

    @Transactional
    public DemoResponse reschedule(Long guardianId, Long demoId, DemoRequest request) {
        validateRequest(request);
        DemoSession demo = demoForUpdate(demoId);
        Application application = demo.getApplication();
        requireGuardian(guardianId, application);
        requireMutablePost(application.getPost());
        if (application.getStatus() != ApplicationStatus.DEMO_SCHEDULED) {
            throw new ConflictException("Only a scheduled demo can be rescheduled.");
        }
        Instant previous = demo.getScheduledAt();
        demo.setScheduledAt(request.scheduledAt());
        demo.setMode(request.mode());
        demo.setLocation(request.location().trim());
        demo.setNotes(trim(request.notes()));
        demoRepository.save(demo);
        TuitionPost post = application.getPost();
        events.publishEvent(new DemoRescheduled(
                demoId, application.getId(), post.getId(), post.getTitle(), guardianId,
                application.getTutor().getId(), previous, demo.getScheduledAt(),
                demo.getMode().name(), demo.getLocation()));
        return response(demo);
    }

    @Transactional
    public void cancel(Long guardianId, Long demoId) {
        DemoSession demo = demoForUpdate(demoId);
        Application application = demo.getApplication();
        requireGuardian(guardianId, application);
        requireMutablePost(application.getPost());
        ApplicationStatus from = application.getStatus();
        application.state().cancelDemo(application);
        TuitionPost post = application.getPost();
        events.publishEvent(new DemoCancelled(
                demoId, application.getId(), post.getId(), post.getTitle(), guardianId,
                application.getTutor().getId(), demo.getScheduledAt()));
        demoRepository.delete(demo);
        applicationRepository.save(application);
        publishStatusChange(application, from);
    }

    private Application applicationForUpdate(Long applicationId) {
        Long postId = applicationRepository.findPostIdByApplicationId(applicationId)
                .orElseThrow(() -> new NotFoundException("Application not found."));
        postRepository.findByIdForUpdate(postId)
                .orElseThrow(() -> new NotFoundException("Application not found."));
        return applicationRepository.findById(applicationId)
                .orElseThrow(() -> new NotFoundException("Application not found."));
    }

    private DemoSession demoForUpdate(Long demoId) {
        Long applicationId = demoRepository.findApplicationIdByDemoId(demoId)
                .orElseThrow(() -> new NotFoundException("Demo not found."));
        applicationForUpdate(applicationId);
        return demoRepository.findById(demoId)
                .orElseThrow(() -> new NotFoundException("Demo not found."));
    }

    private void validateRequest(DemoRequest request) {
        if (request == null || request.scheduledAt() == null
                || !request.scheduledAt().isAfter(clock.instant())) {
            throw new BadRequestException("Choose a future time for the demo.");
        }
        if (request.mode() == null || request.location() == null || request.location().isBlank()
                || request.location().length() > 200
                || (request.notes() != null && request.notes().length() > 500)) {
            throw new BadRequestException("Provide a valid demo mode, location and notes.");
        }
    }

    private static void requireGuardian(Long guardianId, Application application) {
        if (!application.getPost().getGuardian().getId().equals(guardianId)) {
            throw new NotFoundException("Demo not found.");
        }
    }

    private static void requireMutablePost(TuitionPost post) {
        if (post.getStatus() == PostStatus.FILLED || post.getStatus() == PostStatus.CLOSED) {
            throw new ConflictException("Demos cannot be changed after the tuition post is filled or closed.");
        }
    }

    private void publishStatusChange(Application application, ApplicationStatus from) {
        TuitionPost post = application.getPost();
        events.publishEvent(new ApplicationStatusChanged(
                application.getId(), post.getId(), post.getTitle(), post.getGuardian().getId(),
                application.getTutor().getId(), application.getTutor().getName(),
                from.name(), application.getStatus().name()));
    }

    private static String trim(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static DemoResponse response(DemoSession demo) {
        Application application = demo.getApplication();
        TuitionPost post = application.getPost();
        return new DemoResponse(
                demo.getId(), application.getId(), post.getId(), post.getTitle(),
                post.getClassLevel(), post.getMedium(), post.getArea().getName(), post.getSalary(),
                post.getStatus(), post.getGuardian().getId(), post.getGuardian().getName(),
                post.getGuardian().getPhone(), application.getTutor().getId(),
                application.getTutor().getName(), application.getTutor().getPhone(),
                demo.getScheduledAt(), demo.getMode(), demo.getLocation(), demo.getNotes());
    }
}
