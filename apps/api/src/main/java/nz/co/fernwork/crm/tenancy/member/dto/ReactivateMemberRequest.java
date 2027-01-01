package nz.co.fernwork.crm.tenancy.member.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;

/** version is that of the membership as the list showed it. */
public record ReactivateMemberRequest(
        @Schema(requiredMode = REQUIRED) int version) {}
