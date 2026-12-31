package nz.co.fernwork.crm.delivery.review.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.Optional;
import nz.co.fernwork.crm.delivery.review.ReviewStatus;

/**
 * Where the review of a project stands. customerHasEmail tells whether "Ask for a review" can work;
 * customerUnsubscribed warns a member that the customer left marketing mail.
 */
public record ProjectReviewResponse(
        @Schema(requiredMode = REQUIRED) ReviewStatus status,
        Optional<Instant> requestedAt,
        Optional<Integer> rating,
        Optional<String> comment,
        Optional<Instant> answeredAt,
        @Schema(requiredMode = REQUIRED) boolean customerHasEmail,
        @Schema(requiredMode = REQUIRED) boolean customerUnsubscribed) {}
