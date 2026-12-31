package nz.co.fernwork.crm.sales.customer.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Optional;
import java.util.UUID;

/**
 * The known customer a new lead with this email or phone would belong to, if any. Its name is shown also
 * when the member may not open it (mayOpen false): it belongs to a colleague.
 */
public record CustomerMatchResponse(Optional<MatchedCustomerResponse> customer) {

    public record MatchedCustomerResponse(
            @Schema(requiredMode = REQUIRED) UUID id,
            @Schema(requiredMode = REQUIRED) String name,
            Optional<String> companyName,
            @Schema(requiredMode = REQUIRED) boolean mayOpen) {}
}
