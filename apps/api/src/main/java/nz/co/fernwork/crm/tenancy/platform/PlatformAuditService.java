package nz.co.fernwork.crm.tenancy.platform;

import java.net.InetAddress;
import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.tenancy.platform.PlatformAuditLog.About;
import nz.co.fernwork.crm.tenancy.tenant.TenantStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Writes the platform audit log (docs/adr/0017). Each method joins the transaction of the action it records, so
 * the action and its entry are saved together or not at all.
 */
@Service
public class PlatformAuditService {

    private final PlatformAuditLogRepository repository;
    private final Clock clock;

    PlatformAuditService(PlatformAuditLogRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    /** A platform admin signed in. */
    @Transactional
    public void recordLogin(UUID userId, Optional<InetAddress> ipAddress) {
        save(Optional.of(userId), PlatformAuditAction.PLATFORM_LOGIN, About.NOTHING, ipAddress);
    }

    /** A new admin chose their first password with a set-up link. */
    @Transactional
    public void recordAccountSetUp(UUID userId, Optional<InetAddress> ipAddress) {
        save(Optional.of(userId), PlatformAuditAction.ACCOUNT_SET_UP, About.NOTHING, ipAddress);
    }

    /** Somebody chose a new password for the account with a reset link (docs/adr/0023). */
    @Transactional
    public void recordPasswordReset(UUID userId, Optional<InetAddress> ipAddress) {
        save(Optional.of(userId), PlatformAuditAction.PASSWORD_RESET, About.NOTHING, ipAddress);
    }

    /** The api made the user platform admin at start, from the start settings. */
    @Transactional
    void recordPlatformAdminCreated(UUID userId) {
        save(Optional.of(userId), PlatformAuditAction.PLATFORM_ADMIN_CREATED, About.NOTHING, Optional.empty());
    }

    @Transactional
    void recordTenantOpened(UUID platformAdminId, UUID tenantId, Optional<InetAddress> ipAddress) {
        save(Optional.of(platformAdminId), PlatformAuditAction.TENANT_OPENED, About.tenant(tenantId), ipAddress);
    }

    @Transactional
    void recordStatusChanged(
            UUID platformAdminId, UUID tenantId, TenantStatus newStatus, Optional<InetAddress> ipAddress) {
        save(
                Optional.of(platformAdminId),
                PlatformAuditAction.TENANT_STATUS_CHANGED,
                new About(Optional.of(tenantId), Optional.empty(), Optional.of(newStatus)),
                ipAddress);
    }

    @Transactional
    void recordSetupLinkCreated(UUID platformAdminId, UUID tenantId, UUID forUserId, Optional<InetAddress> ipAddress) {
        save(
                Optional.of(platformAdminId),
                PlatformAuditAction.SETUP_LINK_CREATED,
                new About(Optional.of(tenantId), Optional.of(forUserId), Optional.empty()),
                ipAddress);
    }

    private void save(Optional<UUID> userId, PlatformAuditAction action, About about, Optional<InetAddress> ipAddress) {
        repository.save(new PlatformAuditLog(userId, action, about, ipAddress, clock.instant()));
    }
}
