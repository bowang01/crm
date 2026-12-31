package nz.co.fernwork.crm.settings.tenantsettings.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.Optional;

/**
 * Leave a field out, or send it blank, to clear it. The website is a web address such as
 * www.example.co.nz or https://example.co.nz. A business registered for GST must give its GST
 * number (8 or 9 digits, dashes allowed); one that is not registered has its number cleared.
 */
public record SaveCompanyProfileRequest(
        @Schema(requiredMode = REQUIRED) @NotBlank @Size(max = 100)
        String name,

        Optional<@Size(max = 200) String> legalName,
        Optional<@Pattern(regexp = "\\s*(\\d{13})?\\s*", message = "must be 13 digits") String> nzbn,
        @Schema(requiredMode = REQUIRED) boolean gstRegistered,
        Optional<@Pattern(regexp = "\\s*(\\d{2,3}-?\\d{3}-?\\d{3})?\\s*", message = "must be 8 or 9 digits") String>
                gstNumber,
        Optional<@Size(max = 500) String> address,
        Optional<
                        @Size(max = 30)
                        @Pattern(regexp = "[0-9 +()-]*", message = "may hold digits, spaces, +, ( ) and -") String>
                phone,
        Optional<@Email @Size(max = 256) String> email,
        Optional<@Size(max = 300) @Pattern(regexp = WEBSITE, message = "must be a web address") String> website,
        Optional<@Size(max = 30) String> bankAccount,
        @Schema(requiredMode = REQUIRED) int version) {

    /** A host name with a dot, optionally with http(s):// and a path; never another scheme. */
    static final String WEBSITE = "\\s*((https?://)?[A-Za-z0-9-]+(\\.[A-Za-z0-9-]+)+(/\\S*)?)?\\s*";
}
