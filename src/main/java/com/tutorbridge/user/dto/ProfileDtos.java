package com.tutorbridge.user.dto;

import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.tutorbridge.common.TakaAmountDeserializer;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * Request and response DTOs for tutor and guardian profile endpoints.
 */
public final class ProfileDtos {

    private ProfileDtos() {
    }

    public record UpdateTutorProfileRequest(
            @Size(max = 120) String name,
            @Size(max = 30) String phone,
            @NotBlank(message = "Institution is required.") @Size(max = 150) String institution,
            @Size(max = 1000) String bio,
            @NotEmpty(message = "Select at least one subject.") List<@NotBlank String> subjects,
            @NotEmpty(message = "Select at least one class level.") List<@NotBlank String> classLevels,
            @NotEmpty(message = "Select at least one medium.") List<@NotBlank String> mediums,
            @NotEmpty(message = "Select at least one preferred area.") List<@NotBlank String> preferredAreas,
            @NotNull(message = "Minimum salary is required.")
                    @Min(value = 500, message = "Minimum salary must be at least 500 taka.")
                    @JsonDeserialize(using = TakaAmountDeserializer.class)
                    Integer salaryMin,
            @NotNull(message = "Maximum salary is required.")
                    @Min(value = 500, message = "Maximum salary must be at least 500 taka.")
                    @JsonDeserialize(using = TakaAmountDeserializer.class)
                    Integer salaryMax) {
    }

    public record TutorProfileResponse(
            Long id,
            String name,
            String email,
            String phone,
            String institution,
            String bio,
            List<String> subjects,
            List<String> classLevels,
            List<String> mediums,
            List<String> preferredAreas,
            Integer salaryMin,
            Integer salaryMax,
            boolean verified,
            double ratingAvg,
            int ratingCount,
            int completeness,
            boolean readyToApply) {
    }

    public record PublicTutorCardResponse(
            Long id,
            String name,
            String institution,
            String bio,
            List<String> subjects,
            List<String> classLevels,
            List<String> mediums,
            List<String> preferredAreas,
            Integer salaryMin,
            Integer salaryMax,
            boolean verified,
            double ratingAvg,
            int ratingCount) {
    }

    public record UpdateGuardianProfileRequest(
            @Size(max = 120) String name,
            @Size(max = 30) String phone,
            @Size(max = 100) String homeArea,
            @Size(max = 255) String addressLine) {
    }

    public record GuardianProfileResponse(
            Long id,
            String name,
            String email,
            String phone,
            String homeArea,
            String addressLine) {
    }
}
