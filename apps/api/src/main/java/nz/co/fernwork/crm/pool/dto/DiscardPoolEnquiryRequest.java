package nz.co.fernwork.crm.pool.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;

/** Discards an open enquiry; version is the one the member saw. */
public record DiscardPoolEnquiryRequest(
        @Schema(requiredMode = REQUIRED) int version) {}
