package com.tutorbridge.tuition;

import com.tutorbridge.auth.JwtService;
import com.tutorbridge.tuition.dto.PostDtos.CreatePostRequest;
import com.tutorbridge.tuition.dto.PostDtos.CreatePostResponse;
import com.tutorbridge.tuition.dto.PostDtos.MinePostResponse;
import com.tutorbridge.tuition.dto.PostDtos.PostResponse;
import com.tutorbridge.tuition.dto.PostDtos.RecommendedPost;
import com.tutorbridge.tuition.dto.PostDtos.UpdatePostRequest;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST endpoints for guardian tuition post management and tutor browsing/recommendations.
 */
@RestController
@RequestMapping("/api/posts")
public class PostController {

    private final PostService postService;

    public PostController(PostService postService) {
        this.postService = postService;
    }

    @PostMapping
    @PreAuthorize("hasRole('GUARDIAN')")
    @ResponseStatus(HttpStatus.CREATED)
    public CreatePostResponse create(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody CreatePostRequest request) {
        return postService.create(JwtService.userId(jwt), request);
    }

    @GetMapping("/mine")
    @PreAuthorize("hasRole('GUARDIAN')")
    public List<MinePostResponse> mine(@AuthenticationPrincipal Jwt jwt) {
        return postService.mine(JwtService.userId(jwt));
    }

    @GetMapping("/{id}")
    @PreAuthorize("isAuthenticated()")
    public PostResponse get(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        return postService.get(JwtService.userId(jwt), JwtService.role(jwt), id);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('GUARDIAN')")
    public PostResponse update(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long id,
            @Valid @RequestBody UpdatePostRequest request) {
        return postService.update(JwtService.userId(jwt), id, request);
    }

    @PatchMapping("/{id}/close")
    @PreAuthorize("hasRole('GUARDIAN')")
    public PostResponse close(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        return postService.close(JwtService.userId(jwt), id);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('GUARDIAN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        postService.delete(JwtService.userId(jwt), id);
    }

    @GetMapping
    @PreAuthorize("hasRole('TUTOR')")
    public Page<PostResponse> browse(
            @RequestParam(required = false) String subject,
            @RequestParam(required = false) String area,
            @RequestParam(required = false) String classLevel,
            @RequestParam(required = false) Integer minSalary,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return postService.browse(subject, area, classLevel, minSalary, pageable);
    }

    @GetMapping("/recommended")
    @PreAuthorize("hasRole('TUTOR')")
    public List<RecommendedPost> recommended(@AuthenticationPrincipal Jwt jwt) {
        return postService.recommended(JwtService.userId(jwt));
    }
}
