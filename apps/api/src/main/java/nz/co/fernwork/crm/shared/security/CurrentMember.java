package nz.co.fernwork.crm.shared.security;

import java.util.Optional;
import java.util.UUID;

/** The signed-in user inside the current tenant: their membership, role and team. */
public record CurrentMember(
        UUID userId, UUID tenantId, UUID roleId, boolean admin, AccessScope scope, Optional<UUID> teamId) {}
