package com.tutorbridge.tuition;

import com.tutorbridge.catalog.Subject;
import com.tutorbridge.user.UserStatus;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.springframework.data.jpa.domain.Specification;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TuitionPostRepository extends JpaRepository<TuitionPost, Long>, JpaSpecificationExecutor<TuitionPost> {

    List<TuitionPost> findByGuardianIdOrderByCreatedAtDesc(Long guardianId);

    Optional<TuitionPost> findByIdAndGuardianId(Long id, Long guardianId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select post from TuitionPost post where post.id = :id")
    Optional<TuitionPost> findByIdForUpdate(@Param("id") Long id);

    List<TuitionPost> findByStatusInAndGuardianStatus(Collection<PostStatus> statuses, UserStatus guardianStatus);

    long countByStatus(PostStatus status);

    @Override
    @EntityGraph(attributePaths = {"guardian", "area"})
    Page<TuitionPost> findAll(Pageable pageable);

    static Specification<TuitionPost> browse(
            String subject, String area, String classLevel, Integer minSalary) {
        return (root, query, cb) -> {
            if (query != null) {
                query.distinct(true);
            }
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(root.get("status").in(PostStatus.OPEN, PostStatus.IN_REVIEW));
            predicates.add(cb.equal(root.get("guardian").get("status"), UserStatus.ACTIVE));

            if (subject != null && !subject.isBlank()) {
                Join<TuitionPost, Subject> subjectJoin = root.join("subjects");
                predicates.add(cb.equal(
                        cb.lower(subjectJoin.get("name")),
                        subject.trim().toLowerCase(Locale.ROOT)));
            }
            if (area != null && !area.isBlank()) {
                predicates.add(cb.equal(
                        cb.lower(root.get("area").get("name")),
                        area.trim().toLowerCase(Locale.ROOT)));
            }
            if (classLevel != null && !classLevel.isBlank()) {
                predicates.add(cb.equal(
                        cb.lower(root.get("classLevel")),
                        classLevel.trim().toLowerCase(Locale.ROOT)));
            }
            if (minSalary != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("salary"), minSalary));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }
}
