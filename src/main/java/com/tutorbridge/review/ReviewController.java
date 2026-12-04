package com.tutorbridge.review;

import com.tutorbridge.auth.JwtService;
import com.tutorbridge.review.dto.ReviewDtos.ReviewRequest;
import com.tutorbridge.review.dto.ReviewDtos.ReviewResponse;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** REST endpoints for filled-post tutor reviews. */
@RestController
@RequestMapping("/api")
public class ReviewController {

    private final ReviewService reviewService;

    public ReviewController(ReviewService reviewService) {
        this.reviewService = reviewService;
    }

    @PostMapping("/posts/{postId}/review")
    @PreAuthorize("hasRole('GUARDIAN')")
    @ResponseStatus(HttpStatus.CREATED)
    public ReviewResponse create(@AuthenticationPrincipal Jwt jwt, @PathVariable Long postId,
            @Valid @RequestBody ReviewRequest request) {
        return reviewService.create(JwtService.userId(jwt), postId, request);
    }

    @GetMapping("/tutors/{tutorId}/reviews")
    @PreAuthorize("isAuthenticated()")
    public List<ReviewResponse> forTutor(@PathVariable Long tutorId) {
        return reviewService.forTutor(tutorId);
    }

    @PutMapping("/reviews/{id}")
    @PreAuthorize("hasRole('GUARDIAN')")
    public ReviewResponse update(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id,
            @Valid @RequestBody ReviewRequest request) {
        return reviewService.update(JwtService.userId(jwt), id, request);
    }

    @DeleteMapping("/reviews/{id}")
    @PreAuthorize("hasAnyRole('GUARDIAN','ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        reviewService.delete(JwtService.userId(jwt), JwtService.role(jwt), id);
    }
}
