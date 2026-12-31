package nz.co.fernwork.crm.sales.project.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Optional;
import java.util.UUID;

/**
 * The member who takes a project over (user id), within the role's "hand over to" reach. The open tasks and
 * planned meetings of the old owner move along, the note is saved on the project and the new owner is told.
 */
public record HandOverProjectRequest(
        @Schema(requiredMode = REQUIRED) @NotNull UUID toUserId,
        Optional<@Size(max = 2000) String> note,
        @Schema(requiredMode = REQUIRED) int version) {}
