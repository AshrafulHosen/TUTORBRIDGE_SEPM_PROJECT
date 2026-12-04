package com.tutorbridge.admin;

import com.tutorbridge.common.event.DomainEvents.AdminAction;
import com.tutorbridge.user.UserRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/** Records an admin action only after its business transaction successfully commits. */
@Component
public class AuditListener {
    private final AuditLogRepository audits;
    private final UserRepository users;

    public AuditListener(AuditLogRepository audits, UserRepository users) {
        this.audits = audits;
        this.users = users;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onAdminAction(AdminAction event) {
        audits.save(new AuditLog(users.getReferenceById(event.adminId()), event.action(),
                event.targetType(), event.targetId(), event.details()));
    }
}
