package nz.co.fernwork.crm.settings.leadsource.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.settings.leadsource.AssignMode;

/**
 * How the pool enquiries of a website or platform source are assigned. AUTO needs an active member (assignToUserId).
 * defaultEnquiryTypeId, optional and shown, is the type of a lead made from an enquiry that names none.
 */
public record ChangeAssignmentRequest(
        @Schema(requiredMode = REQUIRED) @NotNull AssignMode assignMode,
        Optional<UUID> assignToUserId,
        Optional<UUID> defaultEnquiryTypeId,
        @Schema(requiredMode = REQUIRED) int version) {}
