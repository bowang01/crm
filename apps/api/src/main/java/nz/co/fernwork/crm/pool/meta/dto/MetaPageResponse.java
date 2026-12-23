package nz.co.fernwork.crm.pool.meta.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.pool.meta.MetaPageStatus;

/**
 * A connected Facebook Page and the platform sources that get its Facebook leads (sourceId) and Instagram leads
 * (instagramSourceId); none: that platform's leads are not taken in.
 */
public record MetaPageResponse(
        @Schema(requiredMode = REQUIRED) UUID id,
        @Schema(requiredMode = REQUIRED) String pageId,
        @Schema(requiredMode = REQUIRED) String pageName,
        @Schema(requiredMode = REQUIRED) MetaPageStatus status,
        Optional<UUID> sourceId,
        Optional<UUID> instagramSourceId,
        @Schema(requiredMode = REQUIRED) boolean subscribed,
        @Schema(requiredMode = REQUIRED) int version) {}
