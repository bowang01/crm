package nz.co.fernwork.crm.messaging.signature.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** The signature as the editor holds it; the server cleans it and keeps only the member's own pictures. */
public record SaveSignatureRequest(
        @Schema(requiredMode = REQUIRED) @NotBlank @Size(max = 40_000)
        String bodyHtml) {}
