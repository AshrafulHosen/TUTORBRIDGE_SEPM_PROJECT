package com.tutorbridge.review.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;

/** Request and response records for tutor reviews. */
public final class ReviewDtos {

    private ReviewDtos() {
    }

    public record ReviewRequest(
            @NotNull(message = "Rating is required.")
                    @Min(value = 1, message = "Rating must be between 1 and 5.")
                    @Max(value = 5, message = "Rating must be between 1 and 5.") Integer rating,
            @Size(max = 500, message = "Comment must be 500 characters or fewer.") String comment) {
    }

    public record ReviewResponse(
            Long id,
            Long postId,
            String postTitle,
            Long guardianId,
            String guardianName,
            Long tutorId,
            String tutorName,
            int rating,
            String comment,
            Instant createdAt,
            Instant updatedAt) {
    }
}
