package com.tutorbridge.user;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TutorProfileRepository extends JpaRepository<TutorProfile, Long> {

    Optional<TutorProfile> findByUserId(Long userId);

    @EntityGraph(attributePaths = {"user", "subjects", "preferredAreas", "classLevels", "mediums"})
    List<TutorProfile> findByUserIdIn(Collection<Long> userIds);

    List<TutorProfile> findByUserStatus(UserStatus status);

    long countByVerifiedFalse();
}
