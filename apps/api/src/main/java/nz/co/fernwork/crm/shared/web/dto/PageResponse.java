package nz.co.fernwork.crm.shared.web.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** One page of a list (docs/api-conventions.md): page starts at 1, total counts all matching rows. */
public record PageResponse<T>(
        @Schema(requiredMode = REQUIRED) List<T> items,
        @Schema(requiredMode = REQUIRED) int page,
        @Schema(requiredMode = REQUIRED) int pageSize,
        @Schema(requiredMode = REQUIRED) long total) {}
