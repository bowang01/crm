package nz.co.fernwork.crm.shared.audit;

import java.util.UUID;
import org.springframework.data.repository.Repository;

interface AuditLogRepository extends Repository<AuditLog, UUID> {

    AuditLog save(AuditLog entry);
}
