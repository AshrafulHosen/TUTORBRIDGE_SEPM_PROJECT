package com.tutorbridge.tuition.dto;

import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.tutorbridge.common.TakaAmountDeserializer;
import com.tutorbridge.matching.MatchPart;
import com.tutorbridge.tuition.PostStatus;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;

/**
 * Request and response DTOs for tuition post CRUD and tutor recommendations.
 */
public final class PostDtos {

    private PostDtos() {
    }

    public record CreatePostRequest(
            @NotBlank(message = "Title is required.") @Size(max = 200) String title,
            @NotEmpty(message = "Select at least one subject.") List<@NotBlank String> subjects,
            @NotBlank(message = "Area is required.") String area,
            @NotBlank(message = "Class level is required.") @Size(max = 50) String classLevel,
            @NotBlank(message = "Medium is required.") @Size(max = 50) String medium,
            @NotNull(message = "Salary is required.")
                    @Min(value = 500, message = "Salary must be at least 500 taka.")
                    @JsonDeserialize(using = TakaAmountDeserializer.class)
                    Integer salary,
            @NotNull(message = "Days per week is required.")
                    @Min(value = 1, message = "Days per week must be between 1 and 7.")
                    @Max(value = 7, message = "Days per week must be between 1 and 7.")
                    Integer daysPerWeek,
            @Size(max = 2000) String description) {
    }

    public record UpdatePostRequest(
            @NotBlank(message = "Title is required.") @Size(max = 200) String title,
            @NotEmpty(message = "Select at least one subject.") List<@NotBlank String> subjects,
            @NotBlank(message = "Area is required.") String area,
            @NotBlank(message = "Class level is required.") @Size(max = 50) String classLevel,
            @NotBlank(message = "Medium is required.") @Size(max = 50) String medium,
            @NotNull(message = "Salary is required.")
                    @Min(value = 500, message = "Salary must be at least 500 taka.")
                    @JsonDeserialize(using = TakaAmountDeserializer.class)
                    Integer salary,
            @NotNull(message = "Days per week is required.")
                    @Min(value = 1, message = "Days per week must be between 1 and 7.")
                    @Max(value = 7, message = "Days per week must be between 1 and 7.")
                    Integer daysPerWeek,
            @Size(max = 2000) String description) {
    }

    public record PostResponse(
            Long id,
            Long guardianId,
            String guardianName,
            String area,
            List<String> subjects,
            String title,
            String classLevel,
            String medium,
            int salary,
            int daysPerWeek,
            String description,
            PostStatus status,
            Instant createdAt,
            Instant updatedAt,
            Boolean reviewed,
            Long acceptedApplicationId,
            String acceptedTutorName) {
    }

    public record MinePostResponse(
            PostResponse post,
            long totalApplicants,
            long newApplicants) {
    }

    public record CreatePostResponse(
            PostResponse post,
            int matchedTutorCount,
            List<String> matchedTutorInitials) {
    }

    public record RecommendedPost(
            PostResponse post,
            int score,
            List<MatchPart> breakdown,
            boolean applied) {
    }
}
