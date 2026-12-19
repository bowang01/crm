package nz.co.fernwork.crm.sales.lead.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.Optional;
import nz.co.fernwork.crm.sales.customer.dto.CreateCustomerRequest;

/** The person a new lead is for, as given. Matched to a known customer by email or phone. */
public record LeadPersonRequest(
        @Schema(requiredMode = REQUIRED) @NotBlank @Size(max = 200)
        String name,

        Optional<@Size(max = 200) String> companyName,
        Optional<@Size(max = 100) String> jobTitle,
        Optional<
                        @Size(max = 30)
                        @Pattern(
                                regexp = CreateCustomerRequest.PHONE,
                                message = "may hold digits, spaces, +, ( ) and -")
                        String>
                phone,
        Optional<@Email @Size(max = 256) String> email) {}
