package nz.co.fernwork.crm.sales.project.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

/**
 * One project. The customer is absent when it was deleted; its name is shown also when the member may not
 * open it. leadId is the lead it was won from, which the member may not be allowed to open.
 */
public record ProjectResponse(
        @Schema(requiredMode = REQUIRED) UUID id,
        @Schema(requiredMode = REQUIRED) String name,
        Optional<ProjectCustomerResponse> customer,
        Optional<UUID> leadId,
        @Schema(requiredMode = REQUIRED) ProjectStageResponse stage,
        Optional<ProjectRefResponse> enquiryType,
        Optional<String> description,
        Optional<String> siteAddress,
        Optional<BigDecimal> amount,
        Optional<LocalDate> startDate,
        Optional<LocalDate> dueDate,
        Optional<Instant> completedAt,
        Optional<ProjectRefResponse> owner,
        Optional<ProjectRefResponse> team,
        @Schema(requiredMode = REQUIRED) Instant createdAt,
        @Schema(requiredMode = REQUIRED) Instant updatedAt,
        @Schema(requiredMode = REQUIRED) int version) {

    /** A project status; completed is the fixed Completed status. */
    public record ProjectStageResponse(
            @Schema(requiredMode = REQUIRED) UUID id,
            @Schema(requiredMode = REQUIRED) String name,
            @Schema(requiredMode = REQUIRED) String color,
            @Schema(requiredMode = REQUIRED) boolean completed) {}

    public record ProjectRefResponse(
            @Schema(requiredMode = REQUIRED) UUID id,
            @Schema(requiredMode = REQUIRED) String name) {}

    public record ProjectCustomerResponse(
            @Schema(requiredMode = REQUIRED) UUID id,
            @Schema(requiredMode = REQUIRED) String name,
            @Schema(requiredMode = REQUIRED) boolean mayOpen) {}
}
