package nz.co.fernwork.crm.compliance.privacyrequest.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.Optional;

/**
 * The corrected details of the person. They replace the details of the customer and the copy on each of its
 * leads. Leave a field out, or send it blank, to clear it; the name is required.
 */
public record CorrectPersonRequest(
        @Schema(requiredMode = REQUIRED) @NotBlank @Size(max = 200)
        String name,

        Optional<@Size(max = 200) String> companyName,
        Optional<@Size(max = 100) String> jobTitle,
        Optional<
                        @Size(max = 30)
                        @Pattern(regexp = "[0-9 +()-]*", message = "may hold digits, spaces, +, ( ) and -") String>
                phone,
        Optional<@Email @Size(max = 256) String> email,
        Optional<@Size(max = 200) String> addressLine1,
        Optional<@Size(max = 200) String> addressLine2,
        Optional<@Size(max = 100) String> suburb,
        Optional<@Size(max = 100) String> city,
        Optional<@Pattern(regexp = "\\s*(\\d{4})?\\s*", message = "must be 4 digits") String> postcode,
        Optional<@Size(max = 4000) String> remark) {}
