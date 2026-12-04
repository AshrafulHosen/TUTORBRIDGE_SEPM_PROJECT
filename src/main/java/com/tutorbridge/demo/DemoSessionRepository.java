package com.tutorbridge.demo;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DemoSessionRepository extends JpaRepository<DemoSession, Long> {

    boolean existsByApplicationId(Long applicationId);

    Optional<DemoSession> findByApplicationId(Long applicationId);

    @Query("select demo.application.id from DemoSession demo where demo.id = :demoId")
    Optional<Long> findApplicationIdByDemoId(@Param("demoId") Long demoId);

    List<DemoSession> findByApplicationPostGuardianIdOrApplicationTutorIdOrderByScheduledAtAsc(
            Long guardianId, Long tutorId);
}
