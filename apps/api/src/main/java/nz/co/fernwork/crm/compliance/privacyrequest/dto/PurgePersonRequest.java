package nz.co.fernwork.crm.compliance.privacyrequest.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;

/** Deleting for good cannot be undone, so the caller says that it was confirmed. */
public record PurgePersonRequest(
        @Schema(requiredMode = REQUIRED) @AssertTrue boolean confirmed) {}
