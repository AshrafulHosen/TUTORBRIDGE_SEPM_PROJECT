package com.tutorbridge.application;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ApplicationRepository extends JpaRepository<Application, Long> {

    boolean existsByPostIdAndTutorId(Long postId, Long tutorId);

    boolean existsByPostId(Long postId);

    @EntityGraph(attributePaths = "tutor")
    List<Application> findByPostIdOrderByMatchScoreDesc(Long postId);

    @EntityGraph(attributePaths = "tutor")
    List<Application> findByPostIdAndStatusOrderByMatchScoreDesc(Long postId, ApplicationStatus status);

    @EntityGraph(attributePaths = {"post", "post.area", "post.subjects"})
    List<Application> findByTutorIdOrderByCreatedAtDesc(Long tutorId);

    Optional<Application> findByPostIdAndStatus(Long postId, ApplicationStatus status);

    @Query("select application.post.id from Application application where application.id = :applicationId")
    Optional<Long> findPostIdByApplicationId(@Param("applicationId") Long applicationId);

    long countByPostId(Long postId);

    long countByPostIdAndStatus(Long postId, ApplicationStatus status);

    long countByCreatedAtAfter(Instant since);

    @Query(value = """
            select (created_at at time zone 'Asia/Dhaka')::date as application_day, count(*)
            from applications
            where created_at >= :from and created_at < :until
            group by application_day
            """, nativeQuery = true)
    List<Object[]> countByDhakaDay(@Param("from") Instant from, @Param("until") Instant until);
}
