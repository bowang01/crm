package nz.co.fernwork.crm.tenancy.platform;

import java.util.UUID;
import org.springframework.data.repository.Repository;

interface PlatformAuditLogRepository extends Repository<PlatformAuditLog, UUID> {

    PlatformAuditLog save(PlatformAuditLog entry);
}
