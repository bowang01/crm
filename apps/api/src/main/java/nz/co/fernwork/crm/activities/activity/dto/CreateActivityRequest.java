package nz.co.fernwork.crm.activities.activity.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.activities.activity.ActivityType;

/**
 * An activity on exactly one of a customer, a lead and a project (the customer follows from a lead or
 * project). It happened now unless occurredAt says when; that cannot be in the future. A note can tell
 * colleagues who may open the record (mentionIds); other types cannot.
 */
public record CreateActivityRequest(
        Optional<UUID> customerId,
        Optional<UUID> leadId,
        Optional<UUID> projectId,
        @Schema(requiredMode = REQUIRED) @NotNull ActivityType type,

        @Schema(requiredMode = REQUIRED) @NotBlank @Size(max = 10000)
        String content,

        Optional<Instant> occurredAt,
        Optional<@Size(max = 20) List<@NotNull UUID>> mentionIds) {}
