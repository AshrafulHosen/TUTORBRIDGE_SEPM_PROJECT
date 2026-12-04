package com.tutorbridge.user;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TutorProfileRepository extends JpaRepository<TutorProfile, Long> {

    Optional<TutorProfile> findByUserId(Long userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select profile from TutorProfile profile where profile.user.id = :userId")
    Optional<TutorProfile> findByUserIdForUpdate(@Param("userId") Long userId);

    @EntityGraph(attributePaths = {"user", "subjects", "preferredAreas", "classLevels", "mediums"})
    List<TutorProfile> findByUserIdIn(Collection<Long> userIds);

    List<TutorProfile> findByUserStatus(UserStatus status);

    long countByVerifiedFalse();

    long countByVerifiedFalseAndUserStatus(UserStatus status);

    @Query("select profile.user.id, profile.verified from TutorProfile profile where profile.user.id in :ids")
    List<Object[]> findVerificationByUserIds(@Param("ids") Collection<Long> ids);
}
