package nz.co.fernwork.crm.tenancy.platform;

import java.net.InetAddress;
import java.time.ZoneId;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import nz.co.fernwork.crm.tenancy.member.MembershipService;
import nz.co.fernwork.crm.tenancy.member.MembershipStatus;
import nz.co.fernwork.crm.tenancy.platform.dto.ChangeTenantStatusRequest;
import nz.co.fernwork.crm.tenancy.platform.dto.OpenTenantRequest;
import nz.co.fernwork.crm.tenancy.platform.dto.OpenTenantResponse;
import nz.co.fernwork.crm.tenancy.platform.dto.PlatformTenantResponse;
import nz.co.fernwork.crm.tenancy.role.RoleService;
import nz.co.fernwork.crm.tenancy.tenant.TenantProvisioningService;
import nz.co.fernwork.crm.tenancy.tenant.TenantStatus;
import nz.co.fernwork.crm.tenancy.user.AccountSetupService;
import nz.co.fernwork.crm.tenancy.user.DemoAccounts;
import nz.co.fernwork.crm.tenancy.user.UserAccountService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The platform area (docs/adr/0017): opening, suspending and reactivating businesses. Every method first checks
 * that the signed-in user is an active platform admin; no tenant is needed.
 */
@Service
class PlatformService {

    static final String DEFAULT_TIME_ZONE = "Pacific/Auckland";
    private static final Pattern REGION_ZONE =
            Pattern.compile("(Africa|America|Antarctica|Asia|Atlantic|Australia|Europe|Indian|Pacific)/[A-Za-z_/-]+");

    private final CurrentUser currentUser;
    private final UserAccountService userAccountService;
    private final AccountSetupService accountSetupService;
    private final TenantProvisioningService tenantProvisioningService;
    private final RoleService roleService;
    private final MembershipService membershipService;
    private final PlatformQueries platformQueries;
    private final PlatformAuditService platformAuditService;

    PlatformService(
            CurrentUser currentUser,
            UserAccountService userAccountService,
            AccountSetupService accountSetupService,
            TenantProvisioningService tenantProvisioningService,
            RoleService roleService,
            MembershipService membershipService,
            PlatformQueries platformQueries,
            PlatformAuditService platformAuditService) {
        this.currentUser = currentUser;
        this.userAccountService = userAccountService;
        this.accountSetupService = accountSetupService;
        this.tenantProvisioningService = tenantProvisioningService;
        this.roleService = roleService;
        this.membershipService = membershipService;
        this.platformQueries = platformQueries;
        this.platformAuditService = platformAuditService;
    }

    PageResponse<PlatformTenantResponse> list(Optional<String> q, PageParams page) {
        requirePlatformAdmin();
        return platformQueries.list(q, page);
    }

    /**
     * Opens a business with its first admin and the audit entries, in one transaction. A new admin, or one who
     * never chose a password, gets a set-up link (an older link of theirs stops working); an admin who already
     * signs in elsewhere simply finds the business in their list.
     */
    OpenTenantResponse open(OpenTenantRequest request, Optional<InetAddress> ipAddress) {
        UUID platformAdminId = requirePlatformAdmin();
        if (request.status() == TenantStatus.SUSPENDED) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "A business is opened on trial or active");
        }
        String timeZone = timeZone(request.timeZone());
        String adminName = request.adminName().strip();
        String adminEmail = request.adminEmail().strip();
        return tenantProvisioningService.openTenant(request.name().strip(), timeZone, request.status(), tenantId -> {
            platformAuditService.recordTenantOpened(platformAdminId, tenantId, ipAddress);
            UUID adminId = addFirstAdmin(adminName, adminEmail);
            Optional<String> token = userAccountService.hasPassword(adminId)
                    ? Optional.empty()
                    : Optional.of(accountSetupService.newSetupLink(adminId));
            token.ifPresent(
                    made -> platformAuditService.recordSetupLinkCreated(platformAdminId, tenantId, adminId, ipAddress));
            return new OpenTenantResponse(tenantId, token);
        });
    }

    void changeStatus(UUID tenantId, ChangeTenantStatusRequest request, Optional<InetAddress> ipAddress) {
        UUID platformAdminId = requirePlatformAdmin();
        tenantProvisioningService.changeStatus(
                tenantId,
                request.status(),
                () -> platformAuditService.recordStatusChanged(platformAdminId, tenantId, request.status(), ipAddress));
    }

    /** A new set-up link for an admin of the business who has not chosen a password yet; older links stop working. */
    @Transactional
    String newSetupLink(UUID tenantId, UUID userId, Optional<InetAddress> ipAddress) {
        UUID platformAdminId = requirePlatformAdmin();
        if (!platformQueries.isAdminOf(tenantId, userId)) {
            throw new CrmException(ErrorCode.NOT_FOUND);
        }
        String token = accountSetupService.newSetupLink(userId);
        platformAuditService.recordSetupLinkCreated(platformAdminId, tenantId, userId, ipAddress);
        return token;
    }

    /** Runs inside the new tenant's transaction: the user with that email, or a new one, becomes its Admin. */
    private UUID addFirstAdmin(String name, String email) {
        if (DemoAccounts.isDemoEmail(email)) {
            throw new CrmException(ErrorCode.CONFLICT, "This email belongs to the demo business");
        }
        Optional<UUID> existing = userAccountService.findIdByEmail(email);
        if (existing.isPresent() && !userAccountService.isActive(existing.get())) {
            throw new CrmException(ErrorCode.CONFLICT, "The account with this email is deactivated");
        }
        if (existing.isEmpty() && userAccountService.emailTaken(email)) {
            throw new CrmException(ErrorCode.CONFLICT, "This email belonged to a deleted account; use another one");
        }
        UUID userId = existing.orElseGet(() -> userAccountService.createWithoutPassword(email, name));
        membershipService.addMember(
                userId, roleService.administratorRoleId(), Optional.empty(), MembershipStatus.ACTIVE);
        return userId;
    }

    /**
     * The given time zone, or Pacific/Auckland; VALIDATION_FAILED unless it is a region time zone such as
     * Pacific/Chatham (not UTC, Etc/GMT+12 or EST5EDT).
     */
    static String timeZone(Optional<String> requested) {
        String zone =
                requested.map(String::strip).filter(text -> !text.isEmpty()).orElse(DEFAULT_TIME_ZONE);
        if (!REGION_ZONE.matcher(zone).matches()
                || !ZoneId.getAvailableZoneIds().contains(zone)) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "Unknown time zone");
        }
        return zone;
    }

    private UUID requirePlatformAdmin() {
        UUID userId = currentUser.userId().orElseThrow(() -> new CrmException(ErrorCode.UNAUTHORIZED));
        if (!userAccountService.isPlatformAdmin(userId)) {
            throw new CrmException(ErrorCode.FORBIDDEN);
        }
        return userId;
    }
}
