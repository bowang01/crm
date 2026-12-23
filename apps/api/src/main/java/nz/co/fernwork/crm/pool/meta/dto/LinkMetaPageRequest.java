package nz.co.fernwork.crm.pool.meta.dto;

import java.util.Optional;
import java.util.UUID;

/**
 * The platform sources whose pools get the Page's Facebook leads (sourceId) and Instagram leads (instagramSourceId);
 * an empty one stops taking that platform's leads in. Both are set on every call.
 */
public record LinkMetaPageRequest(Optional<UUID> sourceId, Optional<UUID> instagramSourceId, int version) {}
