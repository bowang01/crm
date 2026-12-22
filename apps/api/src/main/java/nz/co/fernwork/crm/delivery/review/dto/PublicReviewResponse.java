package nz.co.fernwork.crm.delivery.review.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Optional;

/** What the customer sees on the review page: the business, the project, and their answer once given. */
public record PublicReviewResponse(
        @Schema(requiredMode = REQUIRED) String businessName,
        @Schema(requiredMode = REQUIRED) String projectName,
        @Schema(requiredMode = REQUIRED) boolean answered,
        Optional<Integer> rating) {}
