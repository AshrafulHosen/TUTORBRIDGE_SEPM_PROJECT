package com.tutorbridge.review;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.tutorbridge.application.Application;
import com.tutorbridge.application.ApplicationRepository;
import com.tutorbridge.application.ApplicationStatus;
import com.tutorbridge.catalog.Area;
import com.tutorbridge.common.BadRequestException;
import com.tutorbridge.common.ConflictException;
import com.tutorbridge.common.NotFoundException;
import com.tutorbridge.review.dto.ReviewDtos.ReviewRequest;
import com.tutorbridge.support.Fixtures;
import com.tutorbridge.tuition.PostStatus;
import com.tutorbridge.tuition.TuitionPost;
import com.tutorbridge.tuition.TuitionPostRepository;
import com.tutorbridge.user.Role;
import com.tutorbridge.user.TutorProfile;
import com.tutorbridge.user.TutorProfileRepository;
import com.tutorbridge.user.User;
import com.tutorbridge.user.UserRepository;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ReviewServiceTest {

    @Mock ReviewRepository reviews;
    @Mock ApplicationRepository applications;
    @Mock TuitionPostRepository posts;
    @Mock TutorProfileRepository profiles;
    @Mock UserRepository users;

    private ReviewService service;
    private TuitionPost post;
    private User guardian;
    private User tutor;
    private TutorProfile profile;
    private Application accepted;

    @BeforeEach
    void setUp() {
        service = new ReviewService(reviews, applications, posts, profiles, users);
        guardian = Fixtures.guardian(1L, "Guardian", "guardian@review.test");
        tutor = Fixtures.tutorUser(2L, "Tutor", "tutor@review.test");
        post = Fixtures.post(10L, guardian, new Area("Nirala"), Set.of(), "Math tuition", "Class 8", "Bangla", 5000);
        profile = Fixtures.tutorProfile(tutor, Set.of(), Set.of(), Set.of(), Set.of(), null, null);
        accepted = Fixtures.withId(new Application(post, tutor, null, 80), 20L);
        accepted.state().shortlist(accepted);
        accepted.state().scheduleDemo(accepted);
        accepted.state().accept(accepted);
    }

    @Test
    void reviewingBeforeFilledIsConflict() {
        when(posts.findByIdForUpdate(10L)).thenReturn(Optional.of(post));
        assertThatThrownBy(() -> service.create(1L, 10L, request(5)))
                .isInstanceOf(ConflictException.class).hasMessageContaining("filled");
        verifyNoInteractions(profiles);
    }

    @Test
    void anotherGuardianGetsNotFound() {
        post.setStatus(PostStatus.FILLED);
        when(posts.findByIdForUpdate(10L)).thenReturn(Optional.of(post));
        assertThatThrownBy(() -> service.create(99L, 10L, request(5)))
                .isInstanceOf(NotFoundException.class);
        verifyNoInteractions(reviews, profiles);
    }

    @Test
    void secondReviewIsConflict() {
        post.setStatus(PostStatus.FILLED);
        when(posts.findByIdForUpdate(10L)).thenReturn(Optional.of(post));
        when(reviews.existsByPostId(10L)).thenReturn(true);
        assertThatThrownBy(() -> service.create(1L, 10L, request(5)))
                .isInstanceOf(ConflictException.class).hasMessageContaining("already");
        verify(reviews, never()).saveAndFlush(any());
    }

    @Test
    void createTargetsAcceptedTutorAndUpdatesRating() {
        stubCreate();
        when(reviews.saveAndFlush(any(Review.class)))
                .thenAnswer(inv -> Fixtures.withId(inv.getArgument(0), 30L));
        when(reviews.findByTutorIdOrderByCreatedAtDesc(2L)).thenReturn(List.of(review(4)));

        var response = service.create(1L, 10L, request(4));

        assertThat(response.tutorId()).isEqualTo(2L);
        assertThat(response.guardianId()).isEqualTo(1L);
        assertThat(profile.getRatingCount()).isEqualTo(1);
        assertThat(profile.getRatingAvg()).isEqualTo(4.0);
        verify(profiles).save(profile);
    }

    @Test
    void filledPostWithoutAcceptedApplicationCannotBeReviewed() {
        post.setStatus(PostStatus.FILLED);
        when(posts.findByIdForUpdate(10L)).thenReturn(Optional.of(post));
        assertThatThrownBy(() -> service.create(1L, 10L, request(4)))
                .isInstanceOf(ConflictException.class).hasMessageContaining("accepted tutor");
    }

    @Test
    void updateReplacesRatingAndCommentForAuthor() {
        Review review = review(4);
        profile.addRating(4);
        stubReviewForUpdate(review);
        when(profiles.findByUserIdForUpdate(2L)).thenReturn(Optional.of(profile));
        when(reviews.findByTutorIdOrderByCreatedAtDesc(2L)).thenReturn(List.of(review));

        var response = service.update(1L, 30L, new ReviewRequest(2, "  Updated  "));

        assertThat(response.rating()).isEqualTo(2);
        assertThat(response.comment()).isEqualTo("Updated");
        assertThat(profile.getRatingAvg()).isEqualTo(2.0);
        assertThat(profile.getRatingCount()).isEqualTo(1);
    }

    @Test
    void deleteLastReviewResetsTutorRating() {
        Review review = review(4);
        profile.addRating(4);
        stubReviewForUpdate(review);
        when(profiles.findByUserIdForUpdate(2L)).thenReturn(Optional.of(profile));

        service.delete(1L, Role.GUARDIAN, 30L);

        assertThat(profile.getRatingCount()).isZero();
        assertThat(profile.getRatingAvg()).isZero();
        verify(reviews).delete(review);
        verify(reviews).flush();
        verify(profiles).save(profile);
    }

    @Test
    void adminMayDeleteAnotherGuardiansReview() {
        Review review = review(5);
        profile.addRating(5);
        stubReviewForUpdate(review);
        when(profiles.findByUserIdForUpdate(2L)).thenReturn(Optional.of(profile));
        service.delete(99L, Role.ADMIN, 30L);
        verify(reviews).delete(review);
        verify(reviews).flush();
        assertThat(profile.getRatingCount()).isZero();
    }

    @Test
    void anotherGuardianCannotEditOrDelete() {
        Review review = review(5);
        stubReviewForUpdate(review);
        assertThatThrownBy(() -> service.update(99L, 30L, request(1)))
                .isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> service.delete(99L, Role.GUARDIAN, 30L))
                .isInstanceOf(NotFoundException.class);
        assertThat(review.getRating()).isEqualTo(5);
        verifyNoInteractions(profiles);
    }

    @Test
    void removingOneOfTwoReviewsKeepsRemainingAverage() {
        Review review = review(5);
        profile.addRating(3);
        profile.addRating(5);
        stubReviewForUpdate(review);
        when(profiles.findByUserIdForUpdate(2L)).thenReturn(Optional.of(profile));
        when(reviews.findByTutorIdOrderByCreatedAtDesc(2L))
                .thenReturn(List.of(new Review(post, guardian, tutor, 3, "Good")));
        service.delete(1L, Role.GUARDIAN, 30L);
        assertThat(profile.getRatingCount()).isEqualTo(1);
        assertThat(profile.getRatingAvg()).isEqualTo(3.0);
    }

    @Test
    void updatingOneOfThreeReviewsCorrectsRoundedAverageDrift() {
        Review review = review(2);
        profile.addRating(1);
        profile.addRating(2);
        profile.addRating(2);
        assertThat(profile.getRatingAvg()).isEqualTo(1.67);
        stubReviewForUpdate(review);
        when(profiles.findByUserIdForUpdate(2L)).thenReturn(Optional.of(profile));
        when(reviews.findByTutorIdOrderByCreatedAtDesc(2L)).thenReturn(List.of(
                review, new Review(post, guardian, tutor, 1, "Good"),
                new Review(post, guardian, tutor, 2, "Good")));

        service.update(1L, 30L, request(1));

        assertThat(profile.getRatingCount()).isEqualTo(3);
        assertThat(profile.getRatingAvg()).isEqualTo(1.33);
    }

    @Test
    void invalidRatingIsBadRequest() {
        assertThatThrownBy(() -> service.create(1L, 10L, request(6)))
                .isInstanceOf(BadRequestException.class);
        verifyNoInteractions(posts, reviews);
    }

    @Test
    void tutorReviewsAreReturnedNewestFirstByRepository() {
        Review review = review(4);
        when(users.findById(2L)).thenReturn(Optional.of(tutor));
        when(reviews.findByTutorIdOrderByCreatedAtDesc(2L)).thenReturn(List.of(review));
        assertThat(service.forTutor(2L)).extracting(r -> r.rating()).containsExactly(4);
        verify(reviews).findByTutorIdOrderByCreatedAtDesc(2L);
    }

    private void stubCreate() {
        post.setStatus(PostStatus.FILLED);
        when(posts.findByIdForUpdate(10L)).thenReturn(Optional.of(post));
        when(applications.findByPostIdAndStatus(10L, ApplicationStatus.ACCEPTED)).thenReturn(Optional.of(accepted));
        when(profiles.findByUserIdForUpdate(2L)).thenReturn(Optional.of(profile));
    }

    private Review review(int rating) {
        return Fixtures.withId(new Review(post, guardian, tutor, rating, "Good"), 30L);
    }

    private void stubReviewForUpdate(Review review) {
        when(reviews.findPostIdByReviewId(30L)).thenReturn(Optional.of(10L));
        when(posts.findByIdForUpdate(10L)).thenReturn(Optional.of(post));
        when(reviews.findById(30L)).thenReturn(Optional.of(review));
    }

    private static ReviewRequest request(int rating) {
        return new ReviewRequest(rating, "Good");
    }
}
