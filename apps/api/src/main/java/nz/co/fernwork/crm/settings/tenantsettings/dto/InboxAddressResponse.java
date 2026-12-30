package nz.co.fernwork.crm.settings.tenantsettings.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Optional;
import java.util.UUID;

/**
 * The inbox address of the business is key@inboundDomain. The domain is empty when the server has none set up
 * yet, and then no mail can arrive.
 */
public record InboxAddressResponse(
        @Schema(requiredMode = REQUIRED) String key,
        Optional<String> inboundDomain,

        @Schema(description = "The source a lead made from inbox mail starts with (docs/adr/0018)")
        Optional<UUID> inboxLeadSourceId) {}
