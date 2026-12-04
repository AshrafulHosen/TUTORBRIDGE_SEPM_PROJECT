package com.tutorbridge.tuition;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.tutorbridge.application.ApplicationRepository;
import com.tutorbridge.catalog.Area;
import com.tutorbridge.catalog.AreaRepository;
import com.tutorbridge.catalog.Subject;
import com.tutorbridge.catalog.SubjectRepository;
import com.tutorbridge.common.ConflictException;
import com.tutorbridge.common.NotFoundException;
import com.tutorbridge.common.event.DomainEvents;
import com.tutorbridge.matching.MatchPart;
import com.tutorbridge.matching.MatchResult;
import com.tutorbridge.matching.MatchingService;
import com.tutorbridge.review.ReviewRepository;
import com.tutorbridge.support.Fixtures;
import com.tutorbridge.tuition.dto.PostDtos.CreatePostRequest;
import com.tutorbridge.tuition.dto.PostDtos.CreatePostResponse;
import com.tutorbridge.tuition.dto.PostDtos.RecommendedPost;
import com.tutorbridge.tuition.dto.PostDtos.UpdatePostRequest;
import com.tutorbridge.user.Role;
import com.tutorbridge.user.TutorProfile;
import com.tutorbridge.user.TutorProfileRepository;
import com.tutorbridge.user.User;
import com.tutorbridge.user.UserRepository;
import com.tutorbridge.user.UserStatus;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

@ExtendWith(MockitoExtension.class)
class PostServiceTest {

    @Mock
    private TuitionPostRepository tuitionPostRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private TutorProfileRepository tutorProfileRepository;

    @Mock
    private SubjectRepository subjectRepository;

    @Mock
    private AreaRepository areaRepository;

    @Mock
    private ApplicationRepository applicationRepository;

    @Mock
    private ReviewRepository reviewRepository;

    @Mock
    private MatchingService matchingService;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    @InjectMocks
    private PostService postService;

    @Test
    void createPublishesPostPublishedEventWithOnlyTutorsScoringAtLeastFifty() {
        User guardian = Fixtures.guardian(1L, "Farhana Akter", "farhana@example.com");
        Area sonadanga = new Area("Sonadanga");
        Subject math = new Subject("Mathematics");

        User tutorHigh = Fixtures.tutorUser(10L, "Tariq Hasan", "tariq@example.com");
        User tutorLow = Fixtures.tutorUser(11L, "Nabil Rahman", "nabil@example.com");
        User tutorIneligible = Fixtures.tutorUser(12L, "Rafiq Ahmed", "rafiq@example.com");
        TutorProfile pHigh = Fixtures.tutorProfile(tutorHigh, Set.of(math), Set.of(sonadanga), Set.of("Class 9"), Set.of("Bangla"), 4000, 7000);
        TutorProfile pLow = Fixtures.tutorProfile(tutorLow, Set.of(math), Set.of(sonadanga), Set.of("Class 9"), Set.of("Bangla"), 4000, 7000);
        TutorProfile pIneligible = Fixtures.tutorProfile(tutorIneligible, Set.of(math), Set.of(sonadanga), Set.of("Class 8"), Set.of("English"), 4000, 7000);

        when(userRepository.findById(1L)).thenReturn(Optional.of(guardian));
        when(areaRepository.findByNameIgnoreCase("Sonadanga")).thenReturn(Optional.of(sonadanga));
        when(subjectRepository.findByNameIgnoreCase("Mathematics")).thenReturn(Optional.of(math));
        when(tuitionPostRepository.save(any(TuitionPost.class))).thenAnswer(inv -> {
            TuitionPost saved = inv.getArgument(0);
            return Fixtures.withId(saved, 100L);
        });
        when(tutorProfileRepository.findByUserStatus(UserStatus.ACTIVE)).thenReturn(List.of(pHigh, pLow, pIneligible));
        when(matchingService.evaluate(any(TuitionPost.class), eq(pHigh)))
                .thenReturn(new MatchResult(80, true, List.of(), List.of()));
        when(matchingService.evaluate(any(TuitionPost.class), eq(pLow)))
                .thenReturn(new MatchResult(45, true, List.of(), List.of()));
        when(matchingService.evaluate(any(TuitionPost.class), eq(pIneligible)))
                .thenReturn(MatchResult.ineligible(List.of("Doesn't teach Class 9")));

        CreatePostResponse response = postService.create(1L, new CreatePostRequest(
                "Class 9 Math", List.of("Mathematics"), "Sonadanga", "Class 9", "Bangla", 5000, 4, "Details"));

        assertThat(response.matchedTutorCount()).isEqualTo(1);
        assertThat(response.matchedTutorInitials()).containsExactly("TH");

        ArgumentCaptor<DomainEvents.PostPublished> captor = ArgumentCaptor.forClass(DomainEvents.PostPublished.class);
        verify(eventPublisher).publishEvent(captor.capture());
        assertThat(captor.getValue().matchedTutorIds()).containsExactly(10L);
    }

    @Test
    void accessingOrModifyingAnotherGuardiansPostThrowsNotFound() {
        User owner = Fixtures.guardian(1L, "Owner", "owner@example.com");
        TuitionPost post = Fixtures.post(10L, owner, new Area("Boyra"), Set.of(new Subject("Physics")),
                "Physics", "Class 10", "Bangla", 6000);

        when(tuitionPostRepository.findById(10L)).thenReturn(Optional.of(post));
        when(tuitionPostRepository.findByIdAndGuardianId(10L, 2L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> postService.get(2L, Role.GUARDIAN, 10L))
                .isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> postService.update(2L, 10L, new UpdatePostRequest(
                "Title", List.of("Physics"), "Boyra", "Class 10", "Bangla", 6000, 4, null)))
                .isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> postService.close(2L, 10L))
                .isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> postService.delete(2L, 10L))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void updateAndDeleteWithApplicationsThrowConflict() {
        User owner = Fixtures.guardian(1L, "Owner", "owner@example.com");
        TuitionPost post = Fixtures.post(10L, owner, new Area("Boyra"), Set.of(new Subject("Physics")),
                "Physics", "Class 10", "Bangla", 6000);

        when(tuitionPostRepository.findByIdAndGuardianId(10L, 1L)).thenReturn(Optional.of(post));
        when(applicationRepository.existsByPostId(10L)).thenReturn(true);

        assertThatThrownBy(() -> postService.update(1L, 10L, new UpdatePostRequest(
                "Title", List.of("Physics"), "Boyra", "Class 10", "Bangla", 6000, 4, null)))
                .isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> postService.delete(1L, 10L))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void closeFilledPostThrowsConflict() {
        User owner = Fixtures.guardian(1L, "Owner", "owner@example.com");
        TuitionPost post = Fixtures.post(10L, owner, new Area("Boyra"), Set.of(new Subject("Physics")),
                "Physics", "Class 10", "Bangla", 6000);
        post.setStatus(PostStatus.FILLED);

        when(tuitionPostRepository.findByIdAndGuardianId(10L, 1L)).thenReturn(Optional.of(post));

        assertThatThrownBy(() -> postService.close(1L, 10L))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void recommendedDropsScoresBelowFortyAndSortsDescending() {
        User tutorUser = Fixtures.tutorUser(20L, "Tariq", "t@example.com");
        TutorProfile tutor = Fixtures.tutorProfile(tutorUser, Set.of(new Subject("Math")),
                Set.of(new Area("Sonadanga")), Set.of("Class 9"), Set.of("Bangla"), 5000, 8000);

        User guardian = Fixtures.guardian(1L, "Farhana", "g@example.com");
        TuitionPost pLow = Fixtures.post(1L, guardian, new Area("Nirala"), Set.of(new Subject("Math")), "Low", "Class 9", "Bangla", 4000);
        TuitionPost pMid = Fixtures.post(2L, guardian, new Area("Nirala"), Set.of(new Subject("Math")), "Mid", "Class 9", "Bangla", 4500);
        TuitionPost pHigh = Fixtures.post(3L, guardian, new Area("Sonadanga"), Set.of(new Subject("Math")), "High", "Class 9", "Bangla", 6000);

        when(tutorProfileRepository.findByUserId(20L)).thenReturn(Optional.of(tutor));
        when(tuitionPostRepository.findByStatusInAndGuardianStatus(
                List.of(PostStatus.OPEN, PostStatus.IN_REVIEW), UserStatus.ACTIVE))
                .thenReturn(List.of(pLow, pMid, pHigh));

        when(matchingService.evaluate(pLow, tutor)).thenReturn(new MatchResult(35, true, List.of(), List.of()));
        when(matchingService.evaluate(pMid, tutor)).thenReturn(
                new MatchResult(55, true, List.of(new MatchPart("Subject", 1.0, 0.5, "1/1 subjects")), List.of()));
        when(matchingService.evaluate(pHigh, tutor)).thenReturn(
                new MatchResult(90, true, List.of(new MatchPart("Subject", 1.0, 0.5, "1/1 subjects")), List.of()));
        when(applicationRepository.existsByPostIdAndTutorId(2L, 20L)).thenReturn(false);
        when(applicationRepository.existsByPostIdAndTutorId(3L, 20L)).thenReturn(true);

        List<RecommendedPost> results = postService.recommended(20L);

        assertThat(results).hasSize(2);
        assertThat(results.get(0).post().id()).isEqualTo(3L);
        assertThat(results.get(0).score()).isEqualTo(90);
        assertThat(results.get(0).applied()).isTrue();
        assertThat(results.get(1).post().id()).isEqualTo(2L);
        assertThat(results.get(1).score()).isEqualTo(55);
        assertThat(results.get(1).applied()).isFalse();
    }

    @Test
    void suspendedGuardiansPostsAreHiddenFromTutors() {
        User suspendedGuardian = Fixtures.guardian(1L, "Suspended", "s@example.com");
        suspendedGuardian.setStatus(UserStatus.SUSPENDED);
        TuitionPost post = Fixtures.post(10L, suspendedGuardian, new Area("Boyra"),
                Set.of(new Subject("Physics")), "Hidden", "Class 10", "Bangla", 6000);

        when(tuitionPostRepository.findById(10L)).thenReturn(Optional.of(post));

        assertThatThrownBy(() -> postService.get(99L, Role.TUTOR, 10L))
                .isInstanceOf(NotFoundException.class);
        assertThat(postService.get(99L, Role.ADMIN, 10L).id()).isEqualTo(10L);
    }
}
