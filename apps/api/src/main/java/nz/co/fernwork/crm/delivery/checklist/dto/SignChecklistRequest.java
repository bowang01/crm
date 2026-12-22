package nz.co.fernwork.crm.delivery.checklist.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** The name of the person signing and the drawing as a PNG in base64 (at most 300 KB of picture). */
public record SignChecklistRequest(
        @Schema(requiredMode = REQUIRED) @NotBlank @Size(max = 200)
        String signerName,

        @Schema(requiredMode = REQUIRED) @NotBlank @Size(max = 420000)
        String signaturePng,

        @Schema(requiredMode = REQUIRED) int version) {}
