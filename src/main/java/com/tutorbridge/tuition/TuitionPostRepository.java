package com.tutorbridge.tuition;

import com.tutorbridge.user.UserStatus;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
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
}
