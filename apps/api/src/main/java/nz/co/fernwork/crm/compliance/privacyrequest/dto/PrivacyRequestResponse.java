package nz.co.fernwork.crm.compliance.privacyrequest.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.compliance.privacyrequest.PrivacyRequestStatus;
import nz.co.fernwork.crm.compliance.privacyrequest.PrivacyRequestType;

/** A request about one person. After a purge the customer and the name are gone. */
public record PrivacyRequestResponse(
        @Schema(requiredMode = REQUIRED) UUID id,
        @Schema(requiredMode = REQUIRED) PrivacyRequestType type,
        @Schema(requiredMode = REQUIRED) PrivacyRequestStatus status,
        Optional<UUID> customerId,
        Optional<String> personName,
        @Schema(requiredMode = REQUIRED) Instant receivedAt,
        @Schema(requiredMode = REQUIRED) Instant dueAt,
        Optional<Instant> completedAt,
        Optional<String> outcomeNote,
        @Schema(requiredMode = REQUIRED) int version) {}
