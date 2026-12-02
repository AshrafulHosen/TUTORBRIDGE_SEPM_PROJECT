package com.tutorbridge.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.tutorbridge.application.dto.ApplicationDtos.ApplicantResponse;
import com.tutorbridge.application.dto.ApplicationDtos.ApplyRequest;
import com.tutorbridge.catalog.Area;
import com.tutorbridge.catalog.Subject;
import com.tutorbridge.common.ConflictException;
import com.tutorbridge.common.InvalidTransitionException;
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
import com.tutorbridge.user.Role;
import com.tutorbridge.user.TutorProfile;
import com.tutorbridge.user.TutorProfileRepository;
import com.tutorbridge.user.User;
import com.tutorbridge.user.UserStatus;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class ApplicationServiceTest {

    @Mock
    private ApplicationRepository applicationRepository;

    @Mock
    private TuitionPostRepository tuitionPostRepository;

    @Mock
    private TutorProfileRepository tutorProfileRepository;

    @Mock
    private MatchingService matchingService;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    private ApplicationService service;

    @BeforeEach
    void setUp() {
        service = new ApplicationService(
                applicationRepository,
                tuitionPostRepository,
                tutorProfileRepository,
                matchingService,
                eventPublisher);
    }

    @Test
    void incompleteTutorProfileThrowsConflictWithoutScoringOrSaving() {
        TuitionPost post = post(10L, guardian(1L), PostStatus.OPEN);
        TutorProfile incomplete = new TutorProfile(tutor(2L, "01711000111"));
        when(tuitionPostRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(post));
        when(tutorProfileRepository.findByUserId(2L)).thenReturn(Optional.of(incomplete));

        assertThatThrownBy(() -> service.apply(2L, 10L, new ApplyRequest("Hello")))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("Complete your tutor profile");

        verifyNoInteractions(matchingService, eventPublisher);
        verify(applicationRepository, never()).saveAndFlush(any());
    }

    @Test
    void duplicateApplicationThrowsConflictWithoutScoringOrSaving() {
        TuitionPost post = post(10L, guardian(1L), PostStatus.OPEN);
        TutorProfile profile = readyProfile(tutor(2L, "01711000111"));
        when(tuitionPostRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(post));
        when(tutorProfileRepository.findByUserId(2L)).thenReturn(Optional.of(profile));
        when(applicationRepository.existsByPostIdAndTutorId(10L, 2L)).thenReturn(true);

        assertThatThrownBy(() -> service.apply(2L, 10L, new ApplyRequest("Hello")))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("already applied");

        verifyNoInteractions(matchingService, eventPublisher);
        verify(applicationRepository, never()).saveAndFlush(any());
    }

    @Test
    void successfulApplicationStoresActualMatchingScore() {
        prepareSuccessfulApply(true);
        ArgumentCaptor<Application> captor = ArgumentCaptor.forClass(Application.class);

        var response = service.apply(2L, 10L, new ApplyRequest("  I can help.  "));

        verify(applicationRepository).saveAndFlush(captor.capture());
        assertThat(captor.getValue().getMatchScore()).isEqualTo(87);
        assertThat(captor.getValue().getCoverNote()).isEqualTo("I can help.");
        assertThat(response.storedMatchScore()).isEqualTo(87);
    }

    @Test
    void successfulApplicationPublishesSubmittedEvent() {
        prepareSuccessfulApply(true);
        ArgumentCaptor<Object> events = ArgumentCaptor.forClass(Object.class);

        service.apply(2L, 10L, new ApplyRequest("Ready"));

        verify(eventPublisher).publishEvent(events.capture());
        assertThat(events.getValue()).isInstanceOf(ApplicationSubmitted.class);
        ApplicationSubmitted event = (ApplicationSubmitted) events.getValue();
        assertThat(event.applicationId()).isEqualTo(100L);
        assertThat(event.postId()).isEqualTo(10L);
        assertThat(event.tutorId()).isEqualTo(2L);
        assertThat(event.matchScore()).isEqualTo(87);
    }

    @Test
    void firstApplicationMovesPostToInReview() {
        TuitionPost post = prepareSuccessfulApply(true);

        service.apply(2L, 10L, new ApplyRequest(null));

        assertThat(post.getStatus()).isEqualTo(PostStatus.IN_REVIEW);
        verify(tuitionPostRepository).save(post);
    }

    @Test
    void laterApplicationLeavesPostInReview() {
        TuitionPost post = prepareSuccessfulApply(false);
        post.setStatus(PostStatus.IN_REVIEW);

        service.apply(2L, 10L, new ApplyRequest(null));

        assertThat(post.getStatus()).isEqualTo(PostStatus.IN_REVIEW);
        verify(tuitionPostRepository, never()).save(any());
    }

    @Test
    void databaseDuplicateRaceIsReportedAsConflict() {
        TuitionPost post = post(10L, guardian(1L), PostStatus.IN_REVIEW);
        TutorProfile profile = readyProfile(tutor(2L, "01711000111"));
        when(tuitionPostRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(post));
        when(tutorProfileRepository.findByUserId(2L)).thenReturn(Optional.of(profile));
        when(applicationRepository.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("duplicate"));
        when(matchingService.evaluate(post, profile)).thenReturn(match(87));

        assertThatThrownBy(() -> service.apply(2L, 10L, new ApplyRequest(null)))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("already applied");
        verifyNoInteractions(eventPublisher);
    }

    @Test
    void unknownPostReturnsNotFoundBeforeOtherInteractions() {
        when(tuitionPostRepository.findByIdForUpdate(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.apply(2L, 99L, new ApplyRequest(null)))
                .isInstanceOf(NotFoundException.class);

        verifyNoInteractions(tutorProfileRepository, matchingService, eventPublisher);
    }

    @Test
    void suspendedGuardianPostIsHiddenAsNotFound() {
        User suspended = guardian(1L);
        suspended.setStatus(UserStatus.SUSPENDED);
        when(tuitionPostRepository.findByIdForUpdate(10L))
                .thenReturn(Optional.of(post(10L, suspended, PostStatus.OPEN)));

        assertThatThrownBy(() -> service.apply(2L, 10L, new ApplyRequest(null)))
                .isInstanceOf(NotFoundException.class);

        verifyNoInteractions(tutorProfileRepository, matchingService, eventPublisher);
    }

    @Test
    void closedPostRejectsApplication() {
        when(tuitionPostRepository.findByIdForUpdate(10L))
                .thenReturn(Optional.of(post(10L, guardian(1L), PostStatus.CLOSED)));

        assertThatThrownBy(() -> service.apply(2L, 10L, new ApplyRequest(null)))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("not accepting");

        verifyNoInteractions(tutorProfileRepository, matchingService, eventPublisher);
    }

    @Test
    void shortlistingByAnotherGuardianReturnsNotFoundWithoutMutation() {
        Application application = application(100L, post(10L, guardian(1L), PostStatus.IN_REVIEW),
                tutor(2L, "01711000111"), ApplicationStatus.APPLIED);
        prepareLockedApplication(application);

        assertThatThrownBy(() -> service.shortlist(9L, 100L))
                .isInstanceOf(NotFoundException.class);

        assertThat(application.getStatus()).isEqualTo(ApplicationStatus.APPLIED);
        verify(applicationRepository, never()).save(any());
        verifyNoInteractions(eventPublisher);
    }

    @Test
    void successfulShortlistUsesStateAndPublishesStatusEvent() {
        Application application = application(100L, post(10L, guardian(1L), PostStatus.IN_REVIEW),
                tutor(2L, "01711000111"), ApplicationStatus.APPLIED);
        prepareLockedApplication(application);
        when(applicationRepository.save(application)).thenReturn(application);
        ArgumentCaptor<Object> event = ArgumentCaptor.forClass(Object.class);

        var response = service.shortlist(1L, 100L);

        assertThat(response.status()).isEqualTo(ApplicationStatus.SHORTLISTED);
        verify(eventPublisher).publishEvent(event.capture());
        assertThat(event.getValue()).isEqualTo(new ApplicationStatusChanged(
                100L, 10L, "Math tutor", 1L, 2L, "Tutor 2", "APPLIED", "SHORTLISTED"));
    }

    @Test
    void successfulRejectUsesStateAndPublishesStatusEvent() {
        Application application = application(100L, post(10L, guardian(1L), PostStatus.IN_REVIEW),
                tutor(2L, "01711000111"), ApplicationStatus.SHORTLISTED);
        prepareLockedApplication(application);
        when(applicationRepository.save(application)).thenReturn(application);
        ArgumentCaptor<Object> event = ArgumentCaptor.forClass(Object.class);

        var response = service.reject(1L, 100L);

        assertThat(response.status()).isEqualTo(ApplicationStatus.REJECTED);
        verify(eventPublisher).publishEvent(event.capture());
        assertThat(event.getValue()).isEqualTo(new ApplicationStatusChanged(
                100L, 10L, "Math tutor", 1L, 2L, "Tutor 2", "SHORTLISTED", "REJECTED"));
    }

    @Test
    void acceptanceIsAtomicDomainWorkflowForSelectedActiveAndTerminalApplications() {
        TuitionPost post = post(10L, guardian(1L), PostStatus.IN_REVIEW);
        Application selected = application(100L, post, tutor(2L, "01711000111"), ApplicationStatus.DEMO_SCHEDULED);
        Application applied = application(101L, post, tutor(3L, "01711000112"), ApplicationStatus.APPLIED);
        Application shortlisted = application(102L, post, tutor(4L, "01711000113"), ApplicationStatus.SHORTLISTED);
        Application rejected = application(103L, post, tutor(5L, "01711000114"), ApplicationStatus.REJECTED);
        Application withdrawn = application(104L, post, tutor(6L, "01711000115"), ApplicationStatus.WITHDRAWN);
        prepareAcceptance(post, selected, List.of(selected, applied, shortlisted, rejected, withdrawn));
        ArgumentCaptor<Object> events = ArgumentCaptor.forClass(Object.class);

        var response = service.accept(1L, 100L);

        assertThat(response.status()).isEqualTo(ApplicationStatus.ACCEPTED);
        assertThat(post.getStatus()).isEqualTo(PostStatus.FILLED);
        assertThat(applied.getStatus()).isEqualTo(ApplicationStatus.REJECTED);
        assertThat(shortlisted.getStatus()).isEqualTo(ApplicationStatus.REJECTED);
        assertThat(rejected.getStatus()).isEqualTo(ApplicationStatus.REJECTED);
        assertThat(withdrawn.getStatus()).isEqualTo(ApplicationStatus.WITHDRAWN);
        verify(eventPublisher, org.mockito.Mockito.times(4)).publishEvent(events.capture());
        assertThat(events.getAllValues().stream().filter(ApplicationStatusChanged.class::isInstance))
                .hasSize(3);
        PostFilled filled = events.getAllValues().stream()
                .filter(PostFilled.class::isInstance)
                .map(PostFilled.class::cast)
                .findFirst()
                .orElseThrow();
        assertThat(filled.acceptedTutorId()).isEqualTo(2L);
        assertThat(filled.rejectedTutorIds()).containsExactly(3L, 4L);
        verify(tuitionPostRepository).save(post);
    }

    @Test
    void acceptanceOnFilledPostThrowsConflictWithoutLoadingOrPublishingApplications() {
        TuitionPost post = post(10L, guardian(1L), PostStatus.FILLED);
        when(applicationRepository.findPostIdByApplicationId(100L)).thenReturn(Optional.of(10L));
        when(tuitionPostRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(post));

        assertThatThrownBy(() -> service.accept(1L, 100L))
                .isInstanceOf(ConflictException.class);

        verify(applicationRepository, never()).findByPostIdOrderByMatchScoreDesc(anyLong());
        verifyNoInteractions(eventPublisher);
    }

    @Test
    void directAcceptanceFromShortlistedRemainsIllegalAndHasNoSideEffects() {
        TuitionPost post = post(10L, guardian(1L), PostStatus.IN_REVIEW);
        Application selected = application(100L, post, tutor(2L, "01711000111"), ApplicationStatus.SHORTLISTED);
        prepareAcceptance(post, selected, List.of(selected));

        assertThatThrownBy(() -> service.accept(1L, 100L))
                .isInstanceOf(InvalidTransitionException.class);

        assertThat(selected.getStatus()).isEqualTo(ApplicationStatus.SHORTLISTED);
        assertThat(post.getStatus()).isEqualTo(PostStatus.IN_REVIEW);
        verify(applicationRepository, never()).saveAll(any());
        verify(tuitionPostRepository, never()).save(any());
        verifyNoInteractions(eventPublisher);
    }

    @Test
    void withdrawalByAnotherTutorReturnsNotFound() {
        Application application = application(100L, post(10L, guardian(1L), PostStatus.IN_REVIEW),
                tutor(2L, "01711000111"), ApplicationStatus.APPLIED);
        prepareLockedApplication(application);

        assertThatThrownBy(() -> service.withdraw(9L, 100L))
                .isInstanceOf(NotFoundException.class);

        assertThat(application.getStatus()).isEqualTo(ApplicationStatus.APPLIED);
        verifyNoInteractions(eventPublisher);
    }

    @Test
    void withdrawalFromAppliedUsesStateAndPublishesStatusEvent() {
        Application application = application(100L, post(10L, guardian(1L), PostStatus.IN_REVIEW),
                tutor(2L, "01711000111"), ApplicationStatus.APPLIED);
        prepareLockedApplication(application);
        when(applicationRepository.save(application)).thenReturn(application);
        ArgumentCaptor<Object> event = ArgumentCaptor.forClass(Object.class);

        service.withdraw(2L, 100L);

        assertThat(application.getStatus()).isEqualTo(ApplicationStatus.WITHDRAWN);
        verify(eventPublisher).publishEvent(event.capture());
        assertThat(((ApplicationStatusChanged) event.getValue()).fromStatus()).isEqualTo("APPLIED");
        assertThat(((ApplicationStatusChanged) event.getValue()).toStatus()).isEqualTo("WITHDRAWN");
    }

    @Test
    void phoneIsMaskedForAppliedApplicant() {
        ApplicantResponse response = listSingleApplicant(ApplicationStatus.APPLIED);

        assertThat(response.tutor().phone()).isEqualTo("017\u2022\u2022\u2022\u2022\u2022111");
    }

    @Test
    void phoneIsVisibleForShortlistedApplicant() {
        ApplicantResponse response = listSingleApplicant(ApplicationStatus.SHORTLISTED);

        assertThat(response.tutor().phone()).isEqualTo("01711000111");
    }

    @Test
    void applicantStatusFilterUsesFilteredScoreOrderedRepositoryQuery() {
        TuitionPost post = post(10L, guardian(1L), PostStatus.IN_REVIEW);
        when(tuitionPostRepository.findByIdAndGuardianId(10L, 1L)).thenReturn(Optional.of(post));
        when(applicationRepository.findByPostIdAndStatusOrderByMatchScoreDesc(10L, ApplicationStatus.REJECTED))
                .thenReturn(List.of());

        assertThat(service.listForPost(1L, 10L, ApplicationStatus.REJECTED)).isEmpty();

        verify(applicationRepository)
                .findByPostIdAndStatusOrderByMatchScoreDesc(10L, ApplicationStatus.REJECTED);
        verify(applicationRepository, never()).findByPostIdOrderByMatchScoreDesc(10L);
    }

    @Test
    void tutorMineReturnsOnlyRepositoryResultsWithStoredScores() {
        TuitionPost post = post(10L, guardian(1L), PostStatus.IN_REVIEW);
        Application own = application(100L, post, tutor(2L, "01711000111"), ApplicationStatus.APPLIED);
        when(applicationRepository.findByTutorIdOrderByCreatedAtDesc(2L)).thenReturn(List.of(own));

        var responses = service.mine(2L);

        assertThat(responses).singleElement().satisfies(response -> {
            assertThat(response.id()).isEqualTo(100L);
            assertThat(response.storedMatchScore()).isEqualTo(75);
            assertThat(response.post().id()).isEqualTo(10L);
        });
        verify(applicationRepository).findByTutorIdOrderByCreatedAtDesc(2L);
    }

    private TuitionPost prepareSuccessfulApply(boolean firstApplication) {
        TuitionPost post = post(10L, guardian(1L), PostStatus.OPEN);
        TutorProfile profile = readyProfile(tutor(2L, "01711000111"));
        when(tuitionPostRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(post));
        when(tutorProfileRepository.findByUserId(2L)).thenReturn(Optional.of(profile));
        when(applicationRepository.existsByPostId(10L)).thenReturn(!firstApplication);
        when(matchingService.evaluate(post, profile)).thenReturn(match(87));
        when(applicationRepository.saveAndFlush(any(Application.class))).thenAnswer(invocation -> {
            Application application = invocation.getArgument(0);
            id(application, 100L);
            return application;
        });
        return post;
    }

    private ApplicantResponse listSingleApplicant(ApplicationStatus status) {
        TuitionPost post = post(10L, guardian(1L), PostStatus.IN_REVIEW);
        User tutor = tutor(2L, "01711000111");
        TutorProfile profile = readyProfile(tutor);
        Application application = application(100L, post, tutor, status);
        when(tuitionPostRepository.findByIdAndGuardianId(10L, 1L)).thenReturn(Optional.of(post));
        when(applicationRepository.findByPostIdOrderByMatchScoreDesc(10L)).thenReturn(List.of(application));
        when(tutorProfileRepository.findByUserIdIn(List.of(2L))).thenReturn(List.of(profile));
        when(matchingService.evaluate(post, profile)).thenReturn(match(91));

        return service.listForPost(1L, 10L, null).getFirst();
    }

    private void prepareAcceptance(TuitionPost post, Application selected, List<Application> applications) {
        when(applicationRepository.findPostIdByApplicationId(selected.getId())).thenReturn(Optional.of(post.getId()));
        when(tuitionPostRepository.findByIdForUpdate(post.getId())).thenReturn(Optional.of(post));
        when(applicationRepository.findByPostIdOrderByMatchScoreDesc(post.getId())).thenReturn(applications);
    }

    private void prepareLockedApplication(Application application) {
        when(applicationRepository.findPostIdByApplicationId(application.getId()))
                .thenReturn(Optional.of(application.getPost().getId()));
        when(tuitionPostRepository.findByIdForUpdate(application.getPost().getId()))
                .thenReturn(Optional.of(application.getPost()));
        when(applicationRepository.findById(application.getId())).thenReturn(Optional.of(application));
    }

    private static MatchResult match(int score) {
        return new MatchResult(
                score,
                true,
                List.of(new MatchPart("SubjectScoreStrategy", 1.0, 0.5, "1/1 subjects")),
                List.of());
    }

    private static TutorProfile readyProfile(User user) {
        TutorProfile profile = new TutorProfile(user);
        profile.setInstitution("KUET");
        profile.setSubjects(Set.of(new Subject("Mathematics")));
        profile.setPreferredAreas(Set.of(new Area("Sonadanga")));
        profile.setClassLevels(Set.of("Class 9"));
        profile.setMediums(Set.of("Bangla"));
        profile.setSalaryMin(4000);
        profile.setSalaryMax(7000);
        return profile;
    }

    private static TuitionPost post(Long id, User guardian, PostStatus status) {
        TuitionPost post = new TuitionPost(
                guardian,
                new Area("Sonadanga"),
                Set.of(new Subject("Mathematics")),
                "Math tutor",
                "Class 9",
                "Bangla",
                5000,
                4,
                "Help needed");
        post.setStatus(status);
        id(post, id);
        return post;
    }

    private static Application application(
            Long id, TuitionPost post, User tutor, ApplicationStatus desiredStatus) {
        Application application = new Application(post, tutor, "Cover", 75);
        switch (desiredStatus) {
            case APPLIED -> {
            }
            case SHORTLISTED -> application.state().shortlist(application);
            case DEMO_SCHEDULED -> {
                application.state().shortlist(application);
                application.state().scheduleDemo(application);
            }
            case ACCEPTED -> {
                application.state().shortlist(application);
                application.state().scheduleDemo(application);
                application.state().accept(application);
            }
            case REJECTED -> application.state().reject(application);
            case WITHDRAWN -> application.state().withdraw(application);
        }
        id(application, id);
        return application;
    }

    private static User guardian(Long id) {
        User user = new User("Guardian " + id, "guardian" + id + "@test.local", "hash", "01911000111", Role.GUARDIAN);
        id(user, id);
        return user;
    }

    private static User tutor(Long id, String phone) {
        User user = new User("Tutor " + id, "tutor" + id + "@test.local", "hash", phone, Role.TUTOR);
        id(user, id);
        return user;
    }

    private static void id(Object entity, Long id) {
        ReflectionTestUtils.setField(entity, "id", id);
    }
}
