package com.tutorbridge.admin;

import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.EntityGraph;

public interface AuditLogRepository extends JpaRepository<AuditLog, Long> {

    List<AuditLog> findAllByOrderByCreatedAtDesc();

    @EntityGraph(attributePaths = "admin")
    Page<AuditLog> findAllByOrderByCreatedAtDesc(Pageable pageable);
}
