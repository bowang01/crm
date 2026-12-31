package nz.co.fernwork.crm.shared.persistence;

import java.util.Optional;
import java.util.UUID;

/**
 * The tenant of the current thread, read by Hibernate when a session opens (TenantIdentifierResolver).
 *
 * <p>Only the session filter of the tenancy module and {@link TenantTransactionRunner} set it; ArchitectureTests
 * checks that nothing else does. Without a tenant, sessions get {@link #NO_TENANT}, which matches no row.
 */
public final class TenantContext {

    /** Matches no tenant: queries return no rows and inserts fail on the tenant foreign key. */
    static final UUID NO_TENANT = new UUID(0L, 0L);

    /** Hibernate's root tenant: no tenant condition. Only for the reviewed exception in docs/architecture.md. */
    static final UUID ROOT = new UUID(-1L, -1L);

    private static final ThreadLocal<UUID> CURRENT = new ThreadLocal<>();

    private TenantContext() {}

    /** The tenant chosen in the session, or empty before one is chosen. */
    public static Optional<UUID> currentTenant() {
        UUID tenant = CURRENT.get();
        return tenant == null || ROOT.equals(tenant) ? Optional.empty() : Optional.of(tenant);
    }

    public static void bind(UUID tenantId) {
        CURRENT.set(tenantId);
    }

    public static void clear() {
        CURRENT.remove();
    }

    static void bindRoot() {
        CURRENT.set(ROOT);
    }

    /** The value Hibernate uses for a new session. */
    static UUID sessionTenant() {
        UUID tenant = CURRENT.get();
        return tenant == null ? NO_TENANT : tenant;
    }

    /** What is bound now (also the root tenant), to restore it afterwards. */
    static Optional<UUID> snapshot() {
        return Optional.ofNullable(CURRENT.get());
    }

    static void restore(Optional<UUID> snapshot) {
        snapshot.ifPresentOrElse(CURRENT::set, CURRENT::remove);
    }
}
