package com.tutorbridge.application.dto;

import com.tutorbridge.application.ApplicationStatus;
import com.tutorbridge.tuition.PostStatus;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;

/** Request and response DTOs for the application workflow. */
public final class ApplicationDtos {

    private ApplicationDtos() {
    }

    public record ApplyRequest(
            @Size(max = 1000, message = "Cover note must be 1000 characters or fewer.") String coverNote) {
    }

    public record MatchBreakdownResponse(
            String criterion,
            double rawScore,
            double weight,
            String reason) {
    }

    public record TutorSummary(
            Long id,
            String name,
            String phone,
            String institution,
            String bio,
            List<String> subjects,
            boolean verified,
            double ratingAvg,
            int ratingCount) {
        public TutorSummary {
            subjects = subjects == null ? List.of() : List.copyOf(subjects);
        }
    }

    public record PostSummary(
            Long id,
            String title,
            String classLevel,
            String medium,
            String area,
            List<String> subjects,
            int salary,
            int daysPerWeek,
            PostStatus status) {
        public PostSummary {
            subjects = subjects == null ? List.of() : List.copyOf(subjects);
        }
    }

    public record ApplicationCreatedResponse(
            Long id,
            ApplicationStatus status,
            String coverNote,
            int storedMatchScore,
            PostSummary post,
            Instant appliedAt) {
    }

    public record ApplicantResponse(
            Long id,
            ApplicationStatus status,
            String coverNote,
            int storedMatchScore,
            int liveMatchScore,
            boolean liveEligible,
            List<MatchBreakdownResponse> liveBreakdown,
            List<String> liveFilterReasons,
            TutorSummary tutor,
            Instant appliedAt) {
        public ApplicantResponse {
            liveBreakdown = liveBreakdown == null ? List.of() : List.copyOf(liveBreakdown);
            liveFilterReasons = liveFilterReasons == null ? List.of() : List.copyOf(liveFilterReasons);
        }
    }

    public record MyApplicationResponse(
            Long id,
            ApplicationStatus status,
            String coverNote,
            int storedMatchScore,
            PostSummary post,
            Instant appliedAt) {
    }

    public record ApplicationStatusResponse(
            Long id,
            ApplicationStatus status) {
    }
}
