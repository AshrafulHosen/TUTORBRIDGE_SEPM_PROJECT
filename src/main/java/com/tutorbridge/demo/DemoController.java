package com.tutorbridge.demo;

import com.tutorbridge.auth.JwtService;
import com.tutorbridge.demo.dto.DemoDtos.DemoRequest;
import com.tutorbridge.demo.dto.DemoDtos.DemoResponse;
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

/** Participant-scoped demo session endpoints. */
@RestController
@RequestMapping("/api")
public class DemoController {

    private final DemoService demoService;

    public DemoController(DemoService demoService) {
        this.demoService = demoService;
    }

    @PostMapping("/applications/{id}/demo")
    @PreAuthorize("hasRole('GUARDIAN')")
    @ResponseStatus(HttpStatus.CREATED)
    public DemoResponse schedule(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id,
            @Valid @RequestBody DemoRequest request) {
        return demoService.schedule(JwtService.userId(jwt), id, request);
    }

    @GetMapping("/demos/mine")
    @PreAuthorize("hasAnyRole('GUARDIAN','TUTOR')")
    public List<DemoResponse> mine(@AuthenticationPrincipal Jwt jwt) {
        return demoService.mine(JwtService.userId(jwt));
    }

    @GetMapping("/demos/{id}")
    @PreAuthorize("hasAnyRole('GUARDIAN','TUTOR')")
    public DemoResponse get(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        return demoService.get(JwtService.userId(jwt), id);
    }

    @PutMapping("/demos/{id}")
    @PreAuthorize("hasRole('GUARDIAN')")
    public DemoResponse reschedule(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id,
            @Valid @RequestBody DemoRequest request) {
        return demoService.reschedule(JwtService.userId(jwt), id, request);
    }

    @DeleteMapping("/demos/{id}")
    @PreAuthorize("hasRole('GUARDIAN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancel(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        demoService.cancel(JwtService.userId(jwt), id);
    }
}
