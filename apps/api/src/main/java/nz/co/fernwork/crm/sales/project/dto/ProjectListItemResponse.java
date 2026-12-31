package nz.co.fernwork.crm.sales.project.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.sales.project.dto.ProjectResponse.ProjectRefResponse;
import nz.co.fernwork.crm.sales.project.dto.ProjectResponse.ProjectStageResponse;

/** One row of the project list or one card of the board; version lets the board move it. */
public record ProjectListItemResponse(
        @Schema(requiredMode = REQUIRED) UUID id,
        @Schema(requiredMode = REQUIRED) String name,
        Optional<ProjectRefResponse> customer,
        @Schema(requiredMode = REQUIRED) ProjectStageResponse stage,
        Optional<ProjectRefResponse> enquiryType,
        Optional<BigDecimal> amount,
        Optional<LocalDate> dueDate,
        Optional<ProjectRefResponse> owner,
        @Schema(requiredMode = REQUIRED) Instant createdAt,
        Optional<Instant> completedAt,
        @Schema(requiredMode = REQUIRED) int version) {}
