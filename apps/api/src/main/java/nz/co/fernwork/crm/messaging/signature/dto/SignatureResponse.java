package nz.co.fernwork.crm.messaging.signature.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** The signed-in member's email signature in the current business (docs/adr/0018). */
public record SignatureResponse(
        @Schema(description = "Cleaned HTML; empty when the member has no signature")
        Optional<String> bodyHtml,

        @Schema(requiredMode = REQUIRED) List<SignatureImageResponse> images) {

    /** A picture the editor can show and put into the signature. */
    public record SignatureImageResponse(
            @Schema(requiredMode = REQUIRED) UUID id,

            @Schema(requiredMode = REQUIRED, description = "Where the picture is served, also used in the HTML")
            String url,

            @Schema(requiredMode = REQUIRED) long sizeBytes) {}
}
