package com.tutorbridge.admin.dto;

import com.tutorbridge.tuition.PostStatus;
import com.tutorbridge.user.Role;
import com.tutorbridge.user.UserStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** Admin-only response records; no password hashes or authentication data leave the service. */
public final class AdminDtos {
    private AdminDtos() { }

    public record DailyApplications(LocalDate date, long count) { }

    /** Fill rate is 100 × FILLED posts / all posts, or zero when no posts exist. */
    public record PlatformStats(Map<Role, Long> usersByRole, Map<PostStatus, Long> postsByStatus,
            List<DailyApplications> applicationsPerDay, double fillRate,
            long pendingTutorVerifications) { }

    public record AdminUser(Long id, String name, String email, Role role, UserStatus status,
            Boolean verified, Instant createdAt) { }

    public record AdminPost(Long id, String title, PostStatus status, Long guardianId,
            String guardianName, String area, Instant createdAt) { }

    public record AuditEntry(Long id, Long adminId, String adminName, String action,
            String targetType, Long targetId, String details, Instant createdAt) { }
}
