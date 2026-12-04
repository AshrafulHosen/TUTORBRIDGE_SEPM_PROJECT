package com.tutorbridge.admin;

import com.tutorbridge.admin.dto.AdminDtos.AdminPost;
import com.tutorbridge.admin.dto.AdminDtos.AdminUser;
import com.tutorbridge.admin.dto.AdminDtos.AuditEntry;
import com.tutorbridge.admin.dto.AdminDtos.DailyApplications;
import com.tutorbridge.admin.dto.AdminDtos.PlatformStats;
import com.tutorbridge.application.ApplicationRepository;
import com.tutorbridge.common.ConflictException;
import com.tutorbridge.common.NotFoundException;
import com.tutorbridge.common.event.DomainEvents.AdminAction;
import com.tutorbridge.common.event.DomainEvents.UserSuspended;
import com.tutorbridge.tuition.PostStatus;
import com.tutorbridge.tuition.TuitionPost;
import com.tutorbridge.tuition.TuitionPostRepository;
import com.tutorbridge.user.Role;
import com.tutorbridge.user.TutorProfile;
import com.tutorbridge.user.TutorProfileRepository;
import com.tutorbridge.user.User;
import com.tutorbridge.user.UserRepository;
import com.tutorbridge.user.UserStatus;
import jakarta.persistence.criteria.Subquery;
import java.sql.Date;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Administration, aggregate statistics, and user moderation. */
@Service
public class AdminService {
    private final UserRepository users;
    private final TutorProfileRepository profiles;
    private final TuitionPostRepository posts;
    private final ApplicationRepository applications;
    private final AuditLogRepository audits;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public AdminService(UserRepository users, TutorProfileRepository profiles,
            TuitionPostRepository posts, ApplicationRepository applications,
            AuditLogRepository audits, ApplicationEventPublisher events, Clock clock) {
        this.users = users;
        this.profiles = profiles;
        this.posts = posts;
        this.applications = applications;
        this.audits = audits;
        this.events = events;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public PlatformStats stats() {
        Map<Role, Long> userCounts = new EnumMap<>(Role.class);
        Arrays.stream(Role.values()).forEach(role -> userCounts.put(role, users.countByRole(role)));
        Map<PostStatus, Long> postCounts = new EnumMap<>(PostStatus.class);
        Arrays.stream(PostStatus.values()).forEach(status -> postCounts.put(status, posts.countByStatus(status)));

        LocalDate today = LocalDate.now(clock);
        LocalDate firstDay = today.minusDays(13);
        Instant from = firstDay.atStartOfDay(clock.getZone()).toInstant();
        Instant until = today.plusDays(1).atStartOfDay(clock.getZone()).toInstant();
        Map<LocalDate, Long> dailyCounts = new HashMap<>();
        for (Object[] row : applications.countByDhakaDay(from, until)) {
            LocalDate day = row[0] instanceof LocalDate date ? date : ((Date) row[0]).toLocalDate();
            dailyCounts.put(day, ((Number) row[1]).longValue());
        }
        List<DailyApplications> days = new ArrayList<>(14);
        for (int index = 0; index < 14; index++) {
            LocalDate day = firstDay.plusDays(index);
            days.add(new DailyApplications(day, dailyCounts.getOrDefault(day, 0L)));
        }

        long total = postCounts.values().stream().mapToLong(Long::longValue).sum();
        double fillRate = total == 0 ? 0.0
                : Math.round(10000.0 * postCounts.get(PostStatus.FILLED) / total) / 100.0;
        return new PlatformStats(userCounts, postCounts, days, fillRate,
                profiles.countByVerifiedFalseAndUserStatus(UserStatus.ACTIVE));
    }

    @Transactional(readOnly = true)
    public Page<AdminUser> listUsers(String q, Role role, Boolean pending, Pageable pageable) {
        Specification<User> filter = (root, query, cb) -> {
            var predicates = new ArrayList<jakarta.persistence.criteria.Predicate>();
            if (q != null && !q.isBlank()) {
                String term = "%" + q.trim().toLowerCase(Locale.ROOT) + "%";
                predicates.add(cb.or(cb.like(cb.lower(root.get("name")), term),
                        cb.like(cb.lower(root.get("email")), term)));
            }
            if (role != null) {
                predicates.add(cb.equal(root.get("role"), role));
            }
            if (Boolean.TRUE.equals(pending)) {
                predicates.add(cb.equal(root.get("role"), Role.TUTOR));
                predicates.add(cb.equal(root.get("status"), UserStatus.ACTIVE));
                Subquery<Long> pendingProfiles = query.subquery(Long.class);
                var profile = pendingProfiles.from(TutorProfile.class);
                pendingProfiles.select(profile.get("user").get("id"));
                pendingProfiles.where(cb.equal(profile.get("user").get("id"), root.get("id")),
                        cb.isFalse(profile.get("verified")));
                predicates.add(cb.exists(pendingProfiles));
            }
            return cb.and(predicates.toArray(jakarta.persistence.criteria.Predicate[]::new));
        };
        Page<User> page = users.findAll(filter, stable(pageable));
        List<Long> tutorIds = page.getContent().stream()
                .filter(user -> user.getRole() == Role.TUTOR).map(User::getId).toList();
        Map<Long, Boolean> verified = new HashMap<>();
        if (!tutorIds.isEmpty()) {
            for (Object[] row : profiles.findVerificationByUserIds(tutorIds)) {
                verified.put((Long) row[0], (Boolean) row[1]);
            }
        }
        return page.map(user -> response(user, verified.get(user.getId())));
    }

    @Transactional
    public AdminUser verifyTutor(Long adminId, Long userId) {
        User user = user(userId);
        if (user.getRole() != Role.TUTOR) {
            throw new ConflictException("Only tutors can be verified.");
        }
        TutorProfile profile = profiles.findByUserId(userId)
                .orElseThrow(() -> new ConflictException("Tutor profile not found."));
        if (profile.isVerified()) {
            throw new ConflictException("This tutor is already verified.");
        }
        profile.setVerified(true);
        profiles.save(profile);
        audit(adminId, "VERIFY_TUTOR", userId, "Tutor verified");
        return response(user, true);
    }

    @Transactional
    public AdminUser suspend(Long adminId, Long userId) {
        User user = user(userId);
        if (user.getRole() == Role.ADMIN) {
            throw new ConflictException("Administrator accounts cannot be suspended.");
        }
        if (user.isSuspended()) {
            throw new ConflictException("This account is already suspended.");
        }
        user.setStatus(UserStatus.SUSPENDED);
        users.save(user);
        events.publishEvent(new UserSuspended(userId, user.getEmail(), adminId));
        audit(adminId, "SUSPEND_USER", userId, "User suspended");
        return response(user, verification(user));
    }

    @Transactional
    public AdminUser restore(Long adminId, Long userId) {
        User user = user(userId);
        if (user.isActive()) {
            throw new ConflictException("This account is already active.");
        }
        user.setStatus(UserStatus.ACTIVE);
        users.save(user);
        audit(adminId, "RESTORE_USER", userId, "User restored");
        return response(user, verification(user));
    }

    @Transactional(readOnly = true)
    public Page<AdminPost> listPosts(Pageable pageable) {
        return posts.findAll(stable(pageable)).map(AdminService::postResponse);
    }

    @Transactional(readOnly = true)
    public Page<AuditEntry> listAudit(Pageable pageable) {
        return audits.findAllByOrderByCreatedAtDesc(stable(pageable))
                .map(audit -> new AuditEntry(audit.getId(), audit.getAdmin().getId(),
                        audit.getAdmin().getName(), audit.getAction(), audit.getTargetType(),
                        audit.getTargetId(), audit.getDetails(), audit.getCreatedAt()));
    }

    private User user(Long id) {
        return users.findById(id).orElseThrow(() -> new NotFoundException("User not found."));
    }

    private Boolean verification(User user) {
        return user.getRole() == Role.TUTOR
                ? profiles.findByUserId(user.getId()).map(TutorProfile::isVerified).orElse(null) : null;
    }

    private void audit(Long adminId, String action, Long userId, String details) {
        events.publishEvent(new AdminAction(adminId, action, "USER", userId, details, clock.instant()));
    }

    private static AdminUser response(User user, Boolean verified) {
        return new AdminUser(user.getId(), user.getName(), user.getEmail(), user.getRole(),
                user.getStatus(), verified, user.getCreatedAt());
    }

    private static AdminPost postResponse(TuitionPost post) {
        return new AdminPost(post.getId(), post.getTitle(), post.getStatus(),
                post.getGuardian().getId(), post.getGuardian().getName(), post.getArea().getName(),
                post.getCreatedAt());
    }

    private static Pageable stable(Pageable pageable) {
        Sort sort = pageable.getSort().and(Sort.by(Sort.Direction.DESC, "id"));
        return PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), sort);
    }
}
