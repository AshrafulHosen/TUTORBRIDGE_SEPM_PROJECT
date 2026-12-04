package com.tutorbridge.review;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ReviewRepository extends JpaRepository<Review, Long> {

    boolean existsByPostId(Long postId);

    Optional<Review> findByPostId(Long postId);

    List<Review> findByTutorIdOrderByCreatedAtDesc(Long tutorId);

    @Query("select review.post.id from Review review where review.id = :reviewId")
    Optional<Long> findPostIdByReviewId(@Param("reviewId") Long reviewId);
}
