package com.tutorbridge.demo.dto;

import com.tutorbridge.demo.DemoMode;
import com.tutorbridge.tuition.PostStatus;
import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;

/** Request and participant-only response records for demo sessions. */
public final class DemoDtos {

    private DemoDtos() {
    }

    public record DemoRequest(
            @NotNull(message = "Scheduled time is required.")
                    @Future(message = "Choose a future time for the demo.") Instant scheduledAt,
            @NotNull(message = "Demo mode is required.") DemoMode mode,
            @NotBlank(message = "Location is required.")
                    @Size(max = 200, message = "Location must be 200 characters or fewer.") String location,
            @Size(max = 500, message = "Notes must be 500 characters or fewer.") String notes) {
    }

    public record DemoResponse(
            Long id,
            Long applicationId,
            Long postId,
            String postTitle,
            String postClassLevel,
            String postMedium,
            String postArea,
            int postSalary,
            PostStatus postStatus,
            Long guardianId,
            String guardianName,
            String guardianPhone,
            Long tutorId,
            String tutorName,
            String tutorPhone,
            Instant scheduledAt,
            DemoMode mode,
            String location,
            String notes) {
    }
}
