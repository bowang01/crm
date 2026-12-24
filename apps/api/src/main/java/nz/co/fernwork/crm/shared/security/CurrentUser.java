package nz.co.fernwork.crm.shared.security;

import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.springframework.stereotype.Component;

/**
 * The signed-in user of the current request, checked against the database on every request.
 *
 * <p>Only the session filter of the tenancy module binds it; ArchitectureTests checks that nothing
 * else does. Code that needs the user or tenant gets it from here, never from the request.
 */
@Component
public class CurrentUser {

    private record Binding(UUID userId, Optional<CurrentMember> member) {}

    private static final ThreadLocal<Binding> CURRENT = new ThreadLocal<>();

    public static void bind(UUID userId, Optional<CurrentMember> member) {
        CURRENT.set(new Binding(userId, member));
    }

    public static void clear() {
        CURRENT.remove();
    }

    public Optional<UUID> userId() {
        return Optional.ofNullable(CURRENT.get()).map(Binding::userId);
    }

    /** The membership in the current tenant; empty when no tenant has been chosen. */
    public Optional<CurrentMember> member() {
        return Optional.ofNullable(CURRENT.get()).flatMap(Binding::member);
    }

    public CurrentMember requireMember() {
        return member().orElseThrow(() -> new CrmException(ErrorCode.TENANT_REQUIRED));
    }

    /** The member, when their role may change the business settings; FORBIDDEN otherwise. */
    public CurrentMember requireSettingsManager() {
        CurrentMember member = requireMember();
        if (!member.mayManageSettings()) {
            throw new CrmException(ErrorCode.FORBIDDEN);
        }
        return member;
    }

    /** The member, when their role may use the inbox; FORBIDDEN otherwise. */
    public CurrentMember requireInboxUser() {
        CurrentMember member = requireMember();
        if (!member.mayUseInbox()) {
            throw new CrmException(ErrorCode.FORBIDDEN);
        }
        return member;
    }

    /** A member who may make invoices; FORBIDDEN otherwise. */
    public CurrentMember requireInvoiceMaker() {
        CurrentMember member = requireMember();
        if (!member.mayCreateInvoices()) {
            throw new CrmException(ErrorCode.FORBIDDEN);
        }
        return member;
    }

    /** A member who may record payments on invoices; FORBIDDEN otherwise. */
    public CurrentMember requirePaymentRecorder() {
        CurrentMember member = requireMember();
        if (!member.mayRecordPayments()) {
            throw new CrmException(ErrorCode.FORBIDDEN);
        }
        return member;
    }

    /** A member who may use campaigns; FORBIDDEN otherwise. */
    public CurrentMember requireCampaignUser() {
        CurrentMember member = requireMember();
        if (!member.mayUseCampaigns()) {
            throw new CrmException(ErrorCode.FORBIDDEN);
        }
        return member;
    }

    /** A member who may use the pool; FORBIDDEN otherwise. */
    public CurrentMember requirePoolUser() {
        CurrentMember member = requireMember();
        if (!member.mayUsePool()) {
            throw new CrmException(ErrorCode.FORBIDDEN);
        }
        return member;
    }

    /** The bound member, for the entity listener that Hibernate creates outside Spring. */
    public static Optional<CurrentMember> boundMember() {
        return Optional.ofNullable(CURRENT.get()).flatMap(Binding::member);
    }
}
