package nz.co.fernwork.crm.compliance.privacyrequest.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Optional;
import java.util.UUID;

/** A customer that may be the person of a request; deleted customers are included. */
public record PersonMatchResponse(
        @Schema(requiredMode = REQUIRED) UUID id,
        @Schema(requiredMode = REQUIRED) String name,
        Optional<String> companyName,
        Optional<String> email,
        Optional<String> phone,
        @Schema(requiredMode = REQUIRED) boolean deleted) {}
