package nz.co.fernwork.crm.sales.customer.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;

/** The version of the customer the user saw when marking the person as told. */
public record MarkPrivacyNotifiedRequest(
        @Schema(requiredMode = REQUIRED) int version) {}
