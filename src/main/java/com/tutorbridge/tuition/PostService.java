package com.tutorbridge.tuition;

import com.tutorbridge.application.ApplicationRepository;
import com.tutorbridge.application.ApplicationStatus;
import com.tutorbridge.catalog.Area;
import com.tutorbridge.catalog.AreaRepository;
import com.tutorbridge.catalog.Subject;
import com.tutorbridge.catalog.SubjectRepository;
import com.tutorbridge.common.BadRequestException;
import com.tutorbridge.common.ConflictException;
import com.tutorbridge.common.NotFoundException;
import com.tutorbridge.common.event.DomainEvents;
import com.tutorbridge.matching.MatchResult;
import com.tutorbridge.matching.MatchingService;
import com.tutorbridge.review.ReviewRepository;
import com.tutorbridge.tuition.dto.PostDtos.CreatePostRequest;
import com.tutorbridge.tuition.dto.PostDtos.CreatePostResponse;
import com.tutorbridge.tuition.dto.PostDtos.MinePostResponse;
import com.tutorbridge.tuition.dto.PostDtos.PostResponse;
import com.tutorbridge.tuition.dto.PostDtos.RecommendedPost;
import com.tutorbridge.tuition.dto.PostDtos.UpdatePostRequest;
import com.tutorbridge.user.Role;
import com.tutorbridge.user.TutorProfile;
import com.tutorbridge.user.TutorProfileRepository;
import com.tutorbridge.user.User;
import com.tutorbridge.user.UserRepository;
import com.tutorbridge.user.UserStatus;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manages tuition post CRUD, guardian ownership enforcement, and tutor recommendations.
 */
@Service
public class PostService {

    private static final int PUBLISH_MATCH_THRESHOLD = 50;
    private static final int RECOMMEND_MATCH_THRESHOLD = 40;
    private static final int MAX_INITIALS = 8;

    private final TuitionPostRepository tuitionPostRepository;
    private final UserRepository userRepository;
    private final TutorProfileRepository tutorProfileRepository;
    private final SubjectRepository subjectRepository;
    private final AreaRepository areaRepository;
    private final ApplicationRepository applicationRepository;
    private final ReviewRepository reviewRepository;
    private final MatchingService matchingService;
    private final ApplicationEventPublisher eventPublisher;

    public PostService(
            TuitionPostRepository tuitionPostRepository,
            UserRepository userRepository,
            TutorProfileRepository tutorProfileRepository,
            SubjectRepository subjectRepository,
            AreaRepository areaRepository,
            ApplicationRepository applicationRepository,
            ReviewRepository reviewRepository,
            MatchingService matchingService,
            ApplicationEventPublisher eventPublisher) {
        this.tuitionPostRepository = tuitionPostRepository;
        this.userRepository = userRepository;
        this.tutorProfileRepository = tutorProfileRepository;
        this.subjectRepository = subjectRepository;
        this.areaRepository = areaRepository;
        this.applicationRepository = applicationRepository;
        this.reviewRepository = reviewRepository;
        this.matchingService = matchingService;
        this.eventPublisher = eventPublisher;
    }

    @Transactional
    public CreatePostResponse create(Long guardianId, CreatePostRequest request) {
        User guardian = userRepository
                .findById(guardianId)
                .orElseThrow(() -> new NotFoundException("Guardian account not found."));
        Area area = resolveArea(request.area());
        Set<Subject> subjects = resolveSubjects(request.subjects());

        TuitionPost post = tuitionPostRepository.save(new TuitionPost(
                guardian,
                area,
                subjects,
                request.title().trim(),
                request.classLevel().trim(),
                request.medium().trim(),
                request.salary(),
                request.daysPerWeek(),
                request.description() == null ? null : request.description().trim()));

        List<TutorProfile> activeTutors = tutorProfileRepository.findByUserStatus(UserStatus.ACTIVE);
        List<Long> matchedIds = new ArrayList<>();
        List<String> initials = new ArrayList<>();

        for (TutorProfile tutor : activeTutors) {
            MatchResult result = matchingService.evaluate(post, tutor);
            if (result.eligible() && result.score() >= PUBLISH_MATCH_THRESHOLD) {
                matchedIds.add(tutor.getUser().getId());
                if (initials.size() < MAX_INITIALS) {
                    initials.add(extractInitials(tutor.getUser().getName()));
                }
            }
        }

        eventPublisher.publishEvent(
                new DomainEvents.PostPublished(post.getId(), post.getTitle(), guardianId, matchedIds));

        return new CreatePostResponse(toResponse(post), matchedIds.size(), initials);
    }

    @Transactional(readOnly = true)
    public List<MinePostResponse> mine(Long guardianId) {
        return tuitionPostRepository.findByGuardianIdOrderByCreatedAtDesc(guardianId).stream()
                .map(post -> new MinePostResponse(
                        toResponse(post),
                        applicationRepository.countByPostId(post.getId()),
                        applicationRepository.countByPostIdAndStatus(post.getId(), ApplicationStatus.APPLIED)))
                .toList();
    }

    @Transactional(readOnly = true)
    public PostResponse get(Long userId, Role role, Long postId) {
        TuitionPost post = tuitionPostRepository
                .findById(postId)
                .orElseThrow(() -> new NotFoundException("Post not found."));

        if (role == Role.ADMIN) {
            return toResponse(post);
        }
        if (role == Role.GUARDIAN) {
            if (!post.getGuardian().getId().equals(userId)) {
                throw new NotFoundException("Post not found.");
            }
            return ownerResponse(post);
        }
        if (role == Role.TUTOR) {
            boolean openToTutors = (post.getStatus() == PostStatus.OPEN || post.getStatus() == PostStatus.IN_REVIEW)
                    && post.getGuardian().isActive();
            if (!openToTutors) {
                throw new NotFoundException("Post not found.");
            }
            return toResponse(post);
        }
        throw new NotFoundException("Post not found.");
    }

    @Transactional
    public PostResponse update(Long guardianId, Long postId, UpdatePostRequest request) {
        TuitionPost post = ownedPost(guardianId, postId);
        if (post.getStatus() != PostStatus.OPEN) {
            throw new ConflictException("Only open posts without applications can be edited.");
        }
        if (applicationRepository.existsByPostId(postId)) {
            throw new ConflictException("Posts that already have applications cannot be edited.");
        }

        post.setArea(resolveArea(request.area()));
        post.setSubjects(resolveSubjects(request.subjects()));
        post.setTitle(request.title().trim());
        post.setClassLevel(request.classLevel().trim());
        post.setMedium(request.medium().trim());
        post.setSalary(request.salary());
        post.setDaysPerWeek(request.daysPerWeek());
        post.setDescription(request.description() == null ? null : request.description().trim());

        return toResponse(tuitionPostRepository.save(post));
    }

    @Transactional
    public PostResponse close(Long guardianId, Long postId) {
        TuitionPost post = ownedPost(guardianId, postId);
        if (post.getStatus() != PostStatus.OPEN && post.getStatus() != PostStatus.IN_REVIEW) {
            throw new ConflictException("Only open or in-review posts can be closed.");
        }
        post.setStatus(PostStatus.CLOSED);
        return toResponse(tuitionPostRepository.save(post));
    }

    @Transactional
    public void delete(Long guardianId, Long postId) {
        TuitionPost post = ownedPost(guardianId, postId);
        if (applicationRepository.existsByPostId(postId)) {
            throw new ConflictException("Posts that already have applications cannot be deleted.");
        }
        tuitionPostRepository.delete(post);
    }

    @Transactional(readOnly = true)
    public Page<PostResponse> browse(
            String subject, String area, String classLevel, Integer minSalary, Pageable pageable) {
        Pageable effective = pageable.getSort().isSorted()
                ? pageable
                : PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(),
                        Sort.by(Sort.Direction.DESC, "createdAt"));
        return tuitionPostRepository
                .findAll(TuitionPostRepository.browse(subject, area, classLevel, minSalary), effective)
                .map(PostService::toResponse);
    }

    @Transactional(readOnly = true)
    public List<RecommendedPost> recommended(Long tutorId) {
        TutorProfile tutor = tutorProfileRepository
                .findByUserId(tutorId)
                .orElseThrow(() -> new NotFoundException("Tutor profile not found."));

        List<TuitionPost> openPosts = tuitionPostRepository.findByStatusInAndGuardianStatus(
                List.of(PostStatus.OPEN, PostStatus.IN_REVIEW), UserStatus.ACTIVE);

        return openPosts.stream()
                .map(post -> {
                    MatchResult result = matchingService.evaluate(post, tutor);
                    return new EvaluatedPost(post, result);
                })
                .filter(ep -> ep.result().eligible() && ep.result().score() >= RECOMMEND_MATCH_THRESHOLD)
                .sorted(Comparator.comparingInt((EvaluatedPost ep) -> ep.result().score()).reversed()
                        .thenComparing(ep -> ep.post().getCreatedAt(),
                                Comparator.nullsLast(Comparator.reverseOrder())))
                .map(ep -> new RecommendedPost(
                        toResponse(ep.post()),
                        ep.result().score(),
                        ep.result().breakdown(),
                        applicationRepository.existsByPostIdAndTutorId(ep.post().getId(), tutorId)))
                .toList();
    }

    /** Loads a post owned by {@code guardianId}, or throws 404 to hide non-owned resources. */
    @Transactional(readOnly = true)
    public TuitionPost ownedPost(Long guardianId, Long postId) {
        return tuitionPostRepository
                .findByIdAndGuardianId(postId, guardianId)
                .orElseThrow(() -> new NotFoundException("Post not found."));
    }

    private Area resolveArea(String name) {
        String trimmed = name.trim();
        return areaRepository
                .findByNameIgnoreCase(trimmed)
                .orElseThrow(() -> new BadRequestException("Unknown area: " + trimmed));
    }

    private Set<Subject> resolveSubjects(List<String> names) {
        Set<Subject> subjects = new LinkedHashSet<>();
        for (String name : names) {
            String trimmed = name.trim();
            Subject subject = subjectRepository
                    .findByNameIgnoreCase(trimmed)
                    .orElseThrow(() -> new BadRequestException("Unknown subject: " + trimmed));
            subjects.add(subject);
        }
        return subjects;
    }

    private static String extractInitials(String name) {
        if (name == null || name.isBlank()) {
            return "?";
        }
        String[] parts = name.trim().split("\\s+");
        if (parts.length == 1) {
            return parts[0].substring(0, 1).toUpperCase();
        }
        return (parts[0].substring(0, 1) + parts[parts.length - 1].substring(0, 1)).toUpperCase();
    }

    private PostResponse ownerResponse(TuitionPost post) {
        PostResponse base = toResponse(post);
        var accepted = applicationRepository.findByPostIdAndStatus(post.getId(), ApplicationStatus.ACCEPTED);
        return new PostResponse(
                base.id(), base.guardianId(), base.guardianName(), base.area(), base.subjects(),
                base.title(), base.classLevel(), base.medium(), base.salary(), base.daysPerWeek(),
                base.description(), base.status(), base.createdAt(), base.updatedAt(),
                reviewRepository.existsByPostId(post.getId()),
                accepted.map(application -> application.getId()).orElse(null),
                accepted.map(application -> application.getTutor().getName()).orElse(null));
    }

    private static PostResponse toResponse(TuitionPost post) {
        return new PostResponse(
                post.getId(),
                post.getGuardian().getId(),
                post.getGuardian().getName(),
                post.getArea().getName(),
                post.getSubjects().stream().map(Subject::getName).sorted().toList(),
                post.getTitle(),
                post.getClassLevel(),
                post.getMedium(),
                post.getSalary(),
                post.getDaysPerWeek(),
                post.getDescription(),
                post.getStatus(),
                post.getCreatedAt(),
                post.getUpdatedAt(),
                null,
                null,
                null);
    }

    private record EvaluatedPost(TuitionPost post, MatchResult result) {
    }
}
