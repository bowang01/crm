package nz.co.fernwork.crm.pool.google.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * What a Google Ads lead form sends to its webhook (docs/adr/0013-lead-ad-intake.md), the fields the CRM uses. Google
 * may add fields, which are ignored. googleKey is the key the advertiser typed into the form: the intake key of a
 * platform source.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record GoogleLeadRequest(
        @JsonProperty("lead_id") @NotBlank @Size(max = 500) String leadId,

        @JsonProperty("google_key") @NotBlank @Size(max = 100)
        String googleKey,

        @JsonProperty("user_column_data") @Size(max = 100) List<@Valid Column> userColumnData,
        @JsonProperty("form_id") Long formId,
        @JsonProperty("campaign_id") Long campaignId,
        @JsonProperty("is_test") Boolean isTest) {

    /** One answer of the form: column_id names the field, e.g. FULL_NAME; column_name is its label, when sent. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Column(
            @JsonProperty("column_id") @Size(max = 100) String columnId,
            @JsonProperty("column_name") @Size(max = 300) String columnName,
            @JsonProperty("string_value") @Size(max = 5000) String stringValue) {}
}
