package com.tutorbridge.application;

import com.tutorbridge.application.dto.ApplicationDtos.ApplicantResponse;
import com.tutorbridge.application.dto.ApplicationDtos.ApplicationCreatedResponse;
import com.tutorbridge.application.dto.ApplicationDtos.ApplicationStatusResponse;
import com.tutorbridge.application.dto.ApplicationDtos.ApplyRequest;
import com.tutorbridge.application.dto.ApplicationDtos.MyApplicationResponse;
import com.tutorbridge.auth.JwtService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** REST endpoints for the tutor-to-post application workflow. */
@RestController
@RequestMapping("/api")
public class ApplicationController {

    private final ApplicationService applicationService;

    public ApplicationController(ApplicationService applicationService) {
        this.applicationService = applicationService;
    }

    @PostMapping("/posts/{postId}/applications")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('TUTOR')")
    public ApplicationCreatedResponse apply(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long postId,
            @Valid @RequestBody ApplyRequest request) {
        return applicationService.apply(JwtService.userId(jwt), postId, request);
    }

    @GetMapping("/posts/{postId}/applications")
    @PreAuthorize("hasRole('GUARDIAN')")
    public List<ApplicantResponse> listForPost(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long postId,
            @RequestParam(required = false) ApplicationStatus status) {
        return applicationService.listForPost(JwtService.userId(jwt), postId, status);
    }

    @GetMapping("/applications/mine")
    @PreAuthorize("hasRole('TUTOR')")
    public List<MyApplicationResponse> mine(@AuthenticationPrincipal Jwt jwt) {
        return applicationService.mine(JwtService.userId(jwt));
    }

    @PostMapping("/applications/{id}/shortlist")
    @PreAuthorize("hasRole('GUARDIAN')")
    public ApplicationStatusResponse shortlist(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        return applicationService.shortlist(JwtService.userId(jwt), id);
    }

    @PostMapping("/applications/{id}/reject")
    @PreAuthorize("hasRole('GUARDIAN')")
    public ApplicationStatusResponse reject(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        return applicationService.reject(JwtService.userId(jwt), id);
    }

    @PostMapping("/applications/{id}/accept")
    @PreAuthorize("hasRole('GUARDIAN')")
    public ApplicationStatusResponse accept(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        return applicationService.accept(JwtService.userId(jwt), id);
    }

    @PostMapping("/applications/{id}/withdraw")
    @PreAuthorize("hasRole('TUTOR')")
    public ApplicationStatusResponse withdraw(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        return applicationService.withdraw(JwtService.userId(jwt), id);
    }
}
