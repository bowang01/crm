package nz.co.fernwork.crm.delivery.review.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.util.Optional;

public record AnswerReviewRequest(
        @Schema(requiredMode = REQUIRED) @Min(1) @Max(5) int rating, Optional<@Size(max = 2000) String> comment) {}
