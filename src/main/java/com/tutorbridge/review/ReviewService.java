package com.tutorbridge.review;

import com.tutorbridge.application.Application;
import com.tutorbridge.application.ApplicationRepository;
import com.tutorbridge.application.ApplicationStatus;
import com.tutorbridge.common.BadRequestException;
import com.tutorbridge.common.ConflictException;
import com.tutorbridge.common.NotFoundException;
import com.tutorbridge.review.dto.ReviewDtos.ReviewRequest;
import com.tutorbridge.review.dto.ReviewDtos.ReviewResponse;
import com.tutorbridge.tuition.PostStatus;
import com.tutorbridge.tuition.TuitionPost;
import com.tutorbridge.tuition.TuitionPostRepository;
import com.tutorbridge.user.Role;
import com.tutorbridge.user.TutorProfile;
import com.tutorbridge.user.TutorProfileRepository;
import com.tutorbridge.user.User;
import com.tutorbridge.user.UserRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Manages one review per filled post and the accepted tutor's rating summary. */
@Service
public class ReviewService {

    private final ReviewRepository reviewRepository;
    private final ApplicationRepository applicationRepository;
    private final TuitionPostRepository postRepository;
    private final TutorProfileRepository profileRepository;
    private final UserRepository userRepository;

    public ReviewService(
            ReviewRepository reviewRepository,
            ApplicationRepository applicationRepository,
            TuitionPostRepository postRepository,
            TutorProfileRepository profileRepository,
            UserRepository userRepository) {
        this.reviewRepository = reviewRepository;
        this.applicationRepository = applicationRepository;
        this.postRepository = postRepository;
        this.profileRepository = profileRepository;
        this.userRepository = userRepository;
    }

    @Transactional
    public ReviewResponse create(Long guardianId, Long postId, ReviewRequest request) {
        validateRequest(request);
        TuitionPost post = postRepository.findByIdForUpdate(postId)
                .orElseThrow(() -> new NotFoundException("Post not found."));
        if (!post.getGuardian().getId().equals(guardianId)) {
            throw new NotFoundException("Post not found.");
        }
        if (post.getStatus() != PostStatus.FILLED) {
            throw new ConflictException("A post must be filled before it can be reviewed.");
        }
        if (reviewRepository.existsByPostId(postId)) {
            throw new ConflictException("This post has already been reviewed.");
        }
        Application accepted = applicationRepository.findByPostIdAndStatus(postId, ApplicationStatus.ACCEPTED)
                .orElseThrow(() -> new ConflictException("This post has no accepted tutor to review."));
        TutorProfile profile = lockedProfile(accepted.getTutor().getId());
        Review review = reviewRepository.saveAndFlush(new Review(
                post, post.getGuardian(), accepted.getTutor(), request.rating(), trim(request.comment())));
        profile.addRating(review.getRating());
        reconcileRating(profile);
        profileRepository.save(profile);
        return response(review);
    }

    @Transactional(readOnly = true)
    public List<ReviewResponse> forTutor(Long tutorId) {
        User tutor = userRepository.findById(tutorId)
                .orElseThrow(() -> new NotFoundException("Tutor not found."));
        if (tutor.getRole() != Role.TUTOR) {
            throw new NotFoundException("Tutor not found.");
        }
        return reviewRepository.findByTutorIdOrderByCreatedAtDesc(tutorId)
                .stream().map(ReviewService::response).toList();
    }

    @Transactional
    public ReviewResponse update(Long guardianId, Long reviewId, ReviewRequest request) {
        validateRequest(request);
        Review review = reviewForUpdate(reviewId);
        requireAuthor(guardianId, review);
        TutorProfile profile = lockedProfile(review.getTutor().getId());
        profile.replaceRating(review.getRating(), request.rating());
        review.setRating(request.rating());
        review.setComment(trim(request.comment()));
        reviewRepository.saveAndFlush(review);
        reconcileRating(profile);
        profileRepository.save(profile);
        return response(review);
    }

    @Transactional
    public void delete(Long userId, Role role, Long reviewId) {
        Review review = reviewForUpdate(reviewId);
        if (role != Role.ADMIN) {
            requireAuthor(userId, review);
        }
        TutorProfile profile = lockedProfile(review.getTutor().getId());
        profile.removeRating(review.getRating());
        reviewRepository.delete(review);
        reviewRepository.flush();
        reconcileRating(profile);
        profileRepository.save(profile);
    }

    /** Corrects cumulative rounding drift while the tutor profile is exclusively locked. */
    private void reconcileRating(TutorProfile profile) {
        List<Review> reviews = reviewRepository.findByTutorIdOrderByCreatedAtDesc(profile.getUser().getId());
        profile.setRatingCount(reviews.size());
        if (reviews.isEmpty()) {
            profile.setRatingAvg(0.0);
        } else {
            int total = reviews.stream().mapToInt(Review::getRating).sum();
            profile.setRatingAvg(Math.round(total * 100.0 / reviews.size()) / 100.0);
        }
    }

    private Review reviewForUpdate(Long reviewId) {
        Long postId = reviewRepository.findPostIdByReviewId(reviewId)
                .orElseThrow(() -> new NotFoundException("Review not found."));
        postRepository.findByIdForUpdate(postId)
                .orElseThrow(() -> new NotFoundException("Review not found."));
        return reviewRepository.findById(reviewId)
                .orElseThrow(() -> new NotFoundException("Review not found."));
    }

    private TutorProfile lockedProfile(Long tutorId) {
        return profileRepository.findByUserIdForUpdate(tutorId)
                .orElseThrow(() -> new ConflictException("Accepted tutor profile not found."));
    }

    private static void requireAuthor(Long guardianId, Review review) {
        if (!review.getGuardian().getId().equals(guardianId)) {
            throw new NotFoundException("Review not found.");
        }
    }

    private static void validateRequest(ReviewRequest request) {
        if (request == null || request.rating() == null || request.rating() < 1 || request.rating() > 5
                || (request.comment() != null && request.comment().length() > 500)) {
            throw new BadRequestException("Provide a rating from 1 to 5 and a comment of at most 500 characters.");
        }
    }

    private static String trim(String comment) {
        return comment == null || comment.isBlank() ? null : comment.trim();
    }

    private static ReviewResponse response(Review review) {
        return new ReviewResponse(
                review.getId(), review.getPost().getId(), review.getPost().getTitle(),
                review.getGuardian().getId(), review.getGuardian().getName(),
                review.getTutor().getId(), review.getTutor().getName(), review.getRating(),
                review.getComment(), review.getCreatedAt(), review.getUpdatedAt());
    }
}
