package nz.co.fernwork.crm.shared.audit;

import java.net.InetAddress;
import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Writes the audit log of the current tenant. Joins the caller's transaction. */
@Service
public class AuditLogService {

    private final AuditLogRepository auditLogRepository;
    private final Clock clock;

    AuditLogService(AuditLogRepository auditLogRepository, Clock clock) {
        this.auditLogRepository = auditLogRepository;
        this.clock = clock;
    }

    /** A sign-in into the current tenant, with the address it came from. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordLogin(UUID userId, Optional<InetAddress> ipAddress) {
        auditLogRepository.save(new AuditLog(userId, AuditAction.LOGIN, ipAddress.orElse(null), clock.instant()));
    }
}
