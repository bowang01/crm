package nz.co.fernwork.crm.sales.customer.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.Optional;
import java.util.UUID;

/**
 * A customer added by hand. Leave a field out, or send it blank, to leave it empty. Without ownerId the
 * customer is Enquiry only; an owner must be within the role's "create for" reach. The source and its
 * detail cannot change later.
 */
public record CreateCustomerRequest(
        @Schema(requiredMode = REQUIRED) @NotBlank @Size(max = 200)
        String name,

        Optional<@Size(max = 200) String> companyName,
        Optional<@Size(max = 100) String> jobTitle,
        Optional<@Size(max = 30) @Pattern(regexp = PHONE, message = "may hold digits, spaces, +, ( ) and -") String>
                phone,
        Optional<@Email @Size(max = 256) String> email,
        Optional<@Size(max = 200) String> addressLine1,
        Optional<@Size(max = 200) String> addressLine2,
        Optional<@Size(max = 100) String> suburb,
        Optional<@Size(max = 100) String> city,
        Optional<@Pattern(regexp = "\\s*(\\d{4})?\\s*", message = "must be 4 digits") String> postcode,
        Optional<UUID> enquiryTypeId,
        Optional<@Size(max = 4000) String> remark,
        @Schema(requiredMode = REQUIRED) @NotNull UUID sourceId,
        Optional<@Size(max = 300) String> sourceDetail,
        Optional<UUID> ownerId) {

    /** Digits, spaces, +, brackets and dashes; matching compares the digits only. */
    public static final String PHONE = "[0-9 +()-]*";
}
