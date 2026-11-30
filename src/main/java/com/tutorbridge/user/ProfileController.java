package com.tutorbridge.user;

import com.tutorbridge.user.dto.ProfileDtos.GuardianProfileResponse;
import com.tutorbridge.user.dto.ProfileDtos.PublicTutorCardResponse;
import com.tutorbridge.user.dto.ProfileDtos.TutorProfileResponse;
import com.tutorbridge.user.dto.ProfileDtos.UpdateGuardianProfileRequest;
import com.tutorbridge.user.dto.ProfileDtos.UpdateTutorProfileRequest;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST endpoints for tutor and guardian profile management and public tutor cards.
 */
@RestController
@RequestMapping("/api")
public class ProfileController {

    private final ProfileService profileService;

    public ProfileController(ProfileService profileService) {
        this.profileService = profileService;
    }

    @GetMapping("/tutors/me/profile")
    @PreAuthorize("hasRole('TUTOR')")
    public TutorProfileResponse getMyTutorProfile(@AuthenticationPrincipal Jwt jwt) {
        return profileService.getTutorProfile(userId(jwt));
    }

    @PutMapping("/tutors/me/profile")
    @PreAuthorize("hasRole('TUTOR')")
    public TutorProfileResponse updateMyTutorProfile(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody UpdateTutorProfileRequest request) {
        return profileService.updateTutorProfile(userId(jwt), request);
    }

    @GetMapping("/guardians/me/profile")
    @PreAuthorize("hasRole('GUARDIAN')")
    public GuardianProfileResponse getMyGuardianProfile(@AuthenticationPrincipal Jwt jwt) {
        return profileService.getGuardianProfile(userId(jwt));
    }

    @PutMapping("/guardians/me/profile")
    @PreAuthorize("hasRole('GUARDIAN')")
    public GuardianProfileResponse updateMyGuardianProfile(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody UpdateGuardianProfileRequest request) {
        return profileService.updateGuardianProfile(userId(jwt), request);
    }

    @GetMapping("/tutors/{id}")
    @PreAuthorize("isAuthenticated()")
    public PublicTutorCardResponse getTutorCard(@PathVariable Long id) {
        return profileService.getPublicTutorCard(id);
    }

    private static Long userId(Jwt jwt) {
        return Long.parseLong(jwt.getSubject());
    }
}
