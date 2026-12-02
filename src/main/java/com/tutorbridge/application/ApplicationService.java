package com.tutorbridge.application;

import com.tutorbridge.application.dto.ApplicationDtos.ApplicantResponse;
import com.tutorbridge.application.dto.ApplicationDtos.ApplicationCreatedResponse;
import com.tutorbridge.application.dto.ApplicationDtos.ApplicationStatusResponse;
import com.tutorbridge.application.dto.ApplicationDtos.ApplyRequest;
import com.tutorbridge.application.dto.ApplicationDtos.MatchBreakdownResponse;
import com.tutorbridge.application.dto.ApplicationDtos.MyApplicationResponse;
import com.tutorbridge.application.dto.ApplicationDtos.PostSummary;
import com.tutorbridge.application.dto.ApplicationDtos.TutorSummary;
import com.tutorbridge.catalog.Subject;
import com.tutorbridge.common.ConflictException;
import com.tutorbridge.common.NotFoundException;
import com.tutorbridge.common.event.DomainEvents.ApplicationStatusChanged;
import com.tutorbridge.common.event.DomainEvents.ApplicationSubmitted;
import com.tutorbridge.common.event.DomainEvents.PostFilled;
import com.tutorbridge.matching.MatchPart;
import com.tutorbridge.matching.MatchResult;
import com.tutorbridge.matching.MatchingService;
import com.tutorbridge.tuition.PostStatus;
import com.tutorbridge.tuition.TuitionPost;
import com.tutorbridge.tuition.TuitionPostRepository;
import com.tutorbridge.user.TutorProfile;
import com.tutorbridge.user.TutorProfileRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Coordinates application submission, queries, ownership checks, and State-based transitions. */
@Service
public class ApplicationService {

    private static final String APPLICATION_NOT_FOUND = "Application not found.";
    private static final String POST_NOT_FOUND = "Tuition post not found.";

    private final ApplicationRepository applicationRepository;
    private final TuitionPostRepository tuitionPostRepository;
    private final TutorProfileRepository tutorProfileRepository;
    private final MatchingService matchingService;
    private final ApplicationEventPublisher eventPublisher;

    public ApplicationService(
            ApplicationRepository applicationRepository,
            TuitionPostRepository tuitionPostRepository,
            TutorProfileRepository tutorProfileRepository,
            MatchingService matchingService,
            ApplicationEventPublisher eventPublisher) {
        this.applicationRepository = applicationRepository;
        this.tuitionPostRepository = tuitionPostRepository;
        this.tutorProfileRepository = tutorProfileRepository;
        this.matchingService = matchingService;
        this.eventPublisher = eventPublisher;
    }

    @Transactional
    public ApplicationCreatedResponse apply(Long tutorId, Long postId, ApplyRequest request) {
        TuitionPost post = tuitionPostRepository.findByIdForUpdate(postId)
                .orElseThrow(() -> new NotFoundException(POST_NOT_FOUND));
        if (post.getGuardian().isSuspended()) {
            throw new NotFoundException(POST_NOT_FOUND);
        }
        requireAcceptingPost(post);

        TutorProfile tutorProfile = tutorProfileRepository.findByUserId(tutorId)
                .orElseThrow(() -> new ConflictException("Complete your tutor profile before applying."));
        if (!tutorProfile.isReadyToApply()) {
            throw new ConflictException("Complete your tutor profile before applying.");
        }
        if (applicationRepository.existsByPostIdAndTutorId(postId, tutorId)) {
            throw new ConflictException("You have already applied to this tuition post.");
        }

        MatchResult match = matchingService.evaluate(post, tutorProfile);
        boolean firstApplication = !applicationRepository.existsByPostId(postId);
        Application application = new Application(
                post,
                tutorProfile.getUser(),
                normalizeCoverNote(request.coverNote()),
                match.score());

        try {
            application = applicationRepository.saveAndFlush(application);
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException("You have already applied to this tuition post.");
        }

        if (firstApplication && post.getStatus() == PostStatus.OPEN) {
            post.setStatus(PostStatus.IN_REVIEW);
            tuitionPostRepository.save(post);
        }

        eventPublisher.publishEvent(new ApplicationSubmitted(
                application.getId(),
                post.getId(),
                post.getTitle(),
                post.getGuardian().getId(),
                application.getTutor().getId(),
                application.getTutor().getName(),
                application.getMatchScore()));
        return createdResponse(application);
    }

    @Transactional(readOnly = true)
    public List<ApplicantResponse> listForPost(Long guardianId, Long postId, ApplicationStatus status) {
        TuitionPost post = tuitionPostRepository.findByIdAndGuardianId(postId, guardianId)
                .orElseThrow(() -> new NotFoundException(POST_NOT_FOUND));
        List<Application> applications = status == null
                ? applicationRepository.findByPostIdOrderByMatchScoreDesc(postId)
                : applicationRepository.findByPostIdAndStatusOrderByMatchScoreDesc(postId, status);
        Map<Long, TutorProfile> profilesByUserId = tutorProfileRepository.findByUserIdIn(
                        applications.stream().map(application -> application.getTutor().getId()).toList())
                .stream()
                .collect(Collectors.toMap(
                        profile -> profile.getUser().getId(),
                        Function.identity(),
                        (first, duplicate) -> first));
        return applications.stream()
                .map(application -> applicantResponse(post, application, profilesByUserId.get(application.getTutor().getId())))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<MyApplicationResponse> mine(Long tutorId) {
        return applicationRepository.findByTutorIdOrderByCreatedAtDesc(tutorId).stream()
                .map(ApplicationService::myApplicationResponse)
                .toList();
    }

    @Transactional
    public ApplicationStatusResponse shortlist(Long guardianId, Long applicationId) {
        Application application = ownedByGuardianForUpdate(guardianId, applicationId);
        requireMutablePost(application.getPost());
        ApplicationStatus from = application.getStatus();
        application.state().shortlist(application);
        return saveAndPublish(application, from);
    }

    @Transactional
    public ApplicationStatusResponse reject(Long guardianId, Long applicationId) {
        Application application = ownedByGuardianForUpdate(guardianId, applicationId);
        requireMutablePost(application.getPost());
        ApplicationStatus from = application.getStatus();
        application.state().reject(application);
        return saveAndPublish(application, from);
    }

    @Transactional
    public ApplicationStatusResponse accept(Long guardianId, Long applicationId) {
        Long postId = applicationRepository.findPostIdByApplicationId(applicationId)
                .orElseThrow(() -> new NotFoundException(APPLICATION_NOT_FOUND));
        TuitionPost post = tuitionPostRepository.findByIdForUpdate(postId)
                .orElseThrow(() -> new NotFoundException(APPLICATION_NOT_FOUND));
        if (!post.getGuardian().getId().equals(guardianId)) {
            throw new NotFoundException(APPLICATION_NOT_FOUND);
        }
        requireMutablePost(post);

        List<Application> postApplications = applicationRepository.findByPostIdOrderByMatchScoreDesc(postId);
        Application selected = postApplications.stream()
                .filter(application -> application.getId().equals(applicationId))
                .findFirst()
                .orElseThrow(() -> new NotFoundException(APPLICATION_NOT_FOUND));

        List<StatusChange> changes = new ArrayList<>();
        ApplicationStatus selectedFrom = selected.getStatus();
        selected.state().accept(selected);
        changes.add(new StatusChange(selected, selectedFrom));

        List<Long> rejectedTutorIds = new ArrayList<>();
        for (Application other : postApplications) {
            if (other.getId().equals(selected.getId()) || !other.getStatus().isActive()) {
                continue;
            }
            ApplicationStatus from = other.getStatus();
            other.state().reject(other);
            changes.add(new StatusChange(other, from));
            rejectedTutorIds.add(other.getTutor().getId());
        }

        post.setStatus(PostStatus.FILLED);
        applicationRepository.saveAll(changes.stream().map(StatusChange::application).toList());
        tuitionPostRepository.save(post);
        changes.forEach(change -> publishStatusChange(change.application(), change.from()));
        eventPublisher.publishEvent(new PostFilled(
                post.getId(),
                post.getTitle(),
                post.getGuardian().getId(),
                selected.getTutor().getId(),
                rejectedTutorIds));
        return statusResponse(selected);
    }

    @Transactional
    public ApplicationStatusResponse withdraw(Long tutorId, Long applicationId) {
        Application application = applicationForUpdate(applicationId);
        if (!application.getTutor().getId().equals(tutorId)) {
            throw new NotFoundException(APPLICATION_NOT_FOUND);
        }
        ApplicationStatus from = application.getStatus();
        application.state().withdraw(application);
        return saveAndPublish(application, from);
    }

    private Application ownedByGuardianForUpdate(Long guardianId, Long applicationId) {
        Application application = applicationForUpdate(applicationId);
        if (!application.getPost().getGuardian().getId().equals(guardianId)) {
            throw new NotFoundException(APPLICATION_NOT_FOUND);
        }
        return application;
    }

    private Application applicationForUpdate(Long applicationId) {
        Long postId = applicationRepository.findPostIdByApplicationId(applicationId)
                .orElseThrow(() -> new NotFoundException(APPLICATION_NOT_FOUND));
        tuitionPostRepository.findByIdForUpdate(postId)
                .orElseThrow(() -> new NotFoundException(APPLICATION_NOT_FOUND));
        return applicationRepository.findById(applicationId)
                .orElseThrow(() -> new NotFoundException(APPLICATION_NOT_FOUND));
    }

    private void requireAcceptingPost(TuitionPost post) {
        if (post.getStatus() != PostStatus.OPEN && post.getStatus() != PostStatus.IN_REVIEW) {
            throw new ConflictException("This tuition post is not accepting applications.");
        }
    }

    private void requireMutablePost(TuitionPost post) {
        if (post.getStatus() == PostStatus.FILLED || post.getStatus() == PostStatus.CLOSED) {
            throw new ConflictException("Applications cannot be changed after the tuition post is filled or closed.");
        }
    }

    private ApplicationStatusResponse saveAndPublish(Application application, ApplicationStatus from) {
        Application saved = applicationRepository.save(application);
        publishStatusChange(saved, from);
        return statusResponse(saved);
    }

    private void publishStatusChange(Application application, ApplicationStatus from) {
        TuitionPost post = application.getPost();
        eventPublisher.publishEvent(new ApplicationStatusChanged(
                application.getId(),
                post.getId(),
                post.getTitle(),
                post.getGuardian().getId(),
                application.getTutor().getId(),
                application.getTutor().getName(),
                from.name(),
                application.getStatus().name()));
    }

    private ApplicantResponse applicantResponse(
            TuitionPost post, Application application, TutorProfile profile) {
        if (profile == null) {
            throw new NotFoundException("Tutor profile not found.");
        }
        MatchResult liveMatch = matchingService.evaluate(post, profile);
        return new ApplicantResponse(
                application.getId(),
                application.getStatus(),
                application.getCoverNote(),
                application.getMatchScore(),
                liveMatch.score(),
                liveMatch.eligible(),
                liveMatch.breakdown().stream().map(ApplicationService::matchPart).toList(),
                liveMatch.filterReasons(),
                tutorSummary(profile, application.getStatus()),
                application.getCreatedAt());
    }

    private static MatchBreakdownResponse matchPart(MatchPart part) {
        return new MatchBreakdownResponse(part.criterion(), part.rawScore(), part.weight(), part.reason());
    }

    private static TutorSummary tutorSummary(TutorProfile profile, ApplicationStatus status) {
        return new TutorSummary(
                profile.getUser().getId(),
                profile.getUser().getName(),
                visiblePhone(profile.getUser().getPhone(), status),
                profile.getInstitution(),
                profile.getBio(),
                profile.getSubjects().stream().map(Subject::getName).sorted().toList(),
                profile.isVerified(),
                profile.getRatingAvg(),
                profile.getRatingCount());
    }

    static String visiblePhone(String phone, ApplicationStatus status) {
        if (phone == null || status.revealsPhone()) {
            return phone;
        }
        if (phone.length() < 6) {
            return "\u2022\u2022\u2022\u2022\u2022";
        }
        return phone.substring(0, 3) + "\u2022\u2022\u2022\u2022\u2022" + phone.substring(phone.length() - 3);
    }

    private static ApplicationCreatedResponse createdResponse(Application application) {
        return new ApplicationCreatedResponse(
                application.getId(),
                application.getStatus(),
                application.getCoverNote(),
                application.getMatchScore(),
                postSummary(application.getPost()),
                application.getCreatedAt());
    }

    private static MyApplicationResponse myApplicationResponse(Application application) {
        return new MyApplicationResponse(
                application.getId(),
                application.getStatus(),
                application.getCoverNote(),
                application.getMatchScore(),
                postSummary(application.getPost()),
                application.getCreatedAt());
    }

    private static PostSummary postSummary(TuitionPost post) {
        return new PostSummary(
                post.getId(),
                post.getTitle(),
                post.getClassLevel(),
                post.getMedium(),
                post.getArea().getName(),
                post.getSubjects().stream().map(Subject::getName).sorted().toList(),
                post.getSalary(),
                post.getDaysPerWeek(),
                post.getStatus());
    }

    private static ApplicationStatusResponse statusResponse(Application application) {
        return new ApplicationStatusResponse(application.getId(), application.getStatus());
    }

    private static String normalizeCoverNote(String coverNote) {
        if (coverNote == null || coverNote.isBlank()) {
            return null;
        }
        return coverNote.trim();
    }

    private record StatusChange(Application application, ApplicationStatus from) {
    }
}
