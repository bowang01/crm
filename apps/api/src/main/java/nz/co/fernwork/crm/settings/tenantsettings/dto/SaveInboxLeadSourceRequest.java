package nz.co.fernwork.crm.settings.tenantsettings.dto;

import java.util.Optional;
import java.util.UUID;

/** The source a lead made from inbox mail starts with: an active MANUAL source, or none (docs/adr/0018). */
public record SaveInboxLeadSourceRequest(Optional<UUID> leadSourceId) {}
