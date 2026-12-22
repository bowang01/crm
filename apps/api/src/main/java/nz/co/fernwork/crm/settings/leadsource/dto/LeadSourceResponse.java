package nz.co.fernwork.crm.settings.leadsource.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.settings.leadsource.AssignMode;
import nz.co.fernwork.crm.settings.leadsource.LeadSourceKind;

/**
 * A lead source. inUse (whether it can only be hidden) and recordCount (customers and leads) are given
 * only to members who may change the settings, and so is intakeKey: the key in the intake address of a
 * website or platform source (docs/adr/0006-pool-intake.md), empty for MANUAL sources. intakeMailKey is the
 * random part of the mail address of a platform source (docs/adr/0007-email-sms-and-inbox.md). assignMode,
 * assignToUserId and defaultEnquiryTypeId say how its pool enquiries are assigned
 * (docs/adr/0011-conversations-mailboxes-and-pool-assignment.md).
 */
public record LeadSourceResponse(
        @Schema(requiredMode = REQUIRED) UUID id,
        @Schema(requiredMode = REQUIRED) String name,
        @Schema(requiredMode = REQUIRED) LeadSourceKind kind,
        @Schema(requiredMode = REQUIRED) boolean thirdParty,
        @Schema(requiredMode = REQUIRED) boolean active,
        Optional<Boolean> inUse,
        Optional<Long> recordCount,
        Optional<String> intakeKey,
        Optional<String> intakeMailKey,
        @Schema(requiredMode = REQUIRED) AssignMode assignMode,
        Optional<UUID> assignToUserId,
        Optional<UUID> defaultEnquiryTypeId,
        @Schema(requiredMode = REQUIRED) int version) {}
