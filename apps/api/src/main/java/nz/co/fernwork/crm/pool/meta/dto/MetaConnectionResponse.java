package nz.co.fernwork.crm.pool.meta.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/**
 * The Facebook Pages of the business (docs/adr/0013-lead-ad-intake.md). {@code available} is false when the server
 * cannot store tokens or has no Meta app; {@code local} is true when connecting only pretends. {@code webhookUrl} is
 * the address to enter in the Meta app's Webhooks settings.
 */
public record MetaConnectionResponse(
        @Schema(requiredMode = REQUIRED) boolean available,
        @Schema(requiredMode = REQUIRED) boolean local,
        @Schema(requiredMode = REQUIRED) String webhookUrl,
        @Schema(requiredMode = REQUIRED) List<MetaPageResponse> pages) {}
