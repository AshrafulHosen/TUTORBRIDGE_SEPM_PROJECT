package com.tutorbridge.admin;

import com.tutorbridge.admin.dto.AdminDtos.AdminPost;
import com.tutorbridge.admin.dto.AdminDtos.AdminUser;
import com.tutorbridge.admin.dto.AdminDtos.AuditEntry;
import com.tutorbridge.admin.dto.AdminDtos.PlatformStats;
import com.tutorbridge.auth.JwtService;
import com.tutorbridge.user.Role;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin")
@PreAuthorize("hasRole('ADMIN')")
public class AdminController {
    private final AdminService service;

    public AdminController(AdminService service) {
        this.service = service;
    }

    @GetMapping("/stats")
    public PlatformStats stats() { return service.stats(); }

    @GetMapping("/users")
    public Page<AdminUser> users(@RequestParam(required = false) String q,
            @RequestParam(required = false) Role role,
            @RequestParam(required = false) Boolean pending,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC)
            Pageable pageable) {
        return service.listUsers(q, role, pending, pageable);
    }

    @PostMapping("/users/{id}/verify")
    public AdminUser verify(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        return service.verifyTutor(JwtService.userId(jwt), id);
    }

    @PostMapping("/users/{id}/suspend")
    public AdminUser suspend(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        return service.suspend(JwtService.userId(jwt), id);
    }

    @PostMapping("/users/{id}/restore")
    public AdminUser restore(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        return service.restore(JwtService.userId(jwt), id);
    }

    @GetMapping("/posts")
    public Page<AdminPost> posts(@PageableDefault(size = 20, sort = "createdAt",
            direction = Sort.Direction.DESC) Pageable pageable) {
        return service.listPosts(pageable);
    }

    @GetMapping("/audit")
    public Page<AuditEntry> audit(@PageableDefault(size = 20, sort = "createdAt",
            direction = Sort.Direction.DESC) Pageable pageable) {
        return service.listAudit(pageable);
    }
}
