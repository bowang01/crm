package nz.co.fernwork.crm.messaging.provider;

import nz.co.fernwork.crm.shared.mail.DeliveryException;
import org.springframework.http.MediaType;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;

/** Sends through the Twilio Messages API with an alphanumeric sender ID, one way. */
class TwilioSmsSender implements SmsSender {

    private final RestClient restClient;
    private final String accountSid;
    private final String authToken;
    private final String statusCallbackUrl;

    TwilioSmsSender(RestClient restClient, String accountSid, String authToken, String statusCallbackUrl) {
        this.restClient = restClient;
        this.accountSid = accountSid;
        this.authToken = authToken;
        this.statusCallbackUrl = statusCallbackUrl;
    }

    @Override
    public String send(OutgoingSms sms) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("To", sms.to());
        form.add("From", senderId(sms.fromName()));
        form.add("Body", sms.body());
        if (!statusCallbackUrl.isBlank()) {
            form.add("StatusCallback", statusCallbackUrl);
        }
        try {
            JsonNode response = restClient
                    .post()
                    .uri("/2010-04-01/Accounts/{sid}/Messages.json", accountSid)
                    .headers(headers -> headers.setBasicAuth(accountSid, authToken))
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .body(JsonNode.class);
            if (response == null || !response.hasNonNull("sid")) {
                throw new DeliveryException("PROVIDER_BAD_ANSWER", true);
            }
            return response.get("sid").asString();
        } catch (RestClientResponseException e) {
            // 400 (invalid number, unreachable country, blocked) cannot be fixed by trying again; the body can echo the
            // number and is not read
            int status = e.getStatusCode().value();
            if (status == 400 || status == 403 || status == 404) {
                throw new DeliveryException("PROVIDER_REJECTED", false);
            }
            throw new DeliveryException(status == 401 ? "PROVIDER_AUTH" : "PROVIDER_UNAVAILABLE", true);
        } catch (RestClientException e) {
            throw new DeliveryException("PROVIDER_UNAVAILABLE", true);
        }
    }

    /** Letters and digits only, at most 11 characters, and at least one letter. */
    static String senderId(String businessName) {
        String id = businessName.replaceAll("[^A-Za-z0-9 ]", "").strip();
        if (id.length() > 11) {
            id = id.substring(0, 11).strip();
        }
        return id.matches(".*[A-Za-z].*") ? id : "CRM";
    }
}
