package nz.co.fernwork.crm.messaging.provider;

import nz.co.fernwork.crm.shared.mail.EmailSender;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

/**
 * Chooses the real providers when their settings are there, else the senders that deliver nothing
 * (docs/adr/0007-email-sms-and-inbox.md). The settings come from environment variables, never the database.
 */
@Configuration(proxyBeanMethods = false)
class MessagingConfiguration {

    static final String SMS_STATUS_PATH = "/api/v1/public/messages/sms-status";

    @Bean
    EmailSender emailSender(
            @Value("${crm.messaging.postmark.server-token:}") String serverToken,
            @Value("${crm.messaging.postmark.api-url:https://api.postmarkapp.com}") String apiUrl,
            @Value("${crm.messaging.from-address:}") String fromAddress) {
        if (serverToken.isBlank() || fromAddress.isBlank()) {
            return new LocalEmailSender();
        }
        return new PostmarkEmailSender(RestClient.builder().baseUrl(apiUrl).build(), serverToken, fromAddress);
    }

    @Bean
    SmsSender smsSender(
            @Value("${crm.messaging.twilio.account-sid:}") String accountSid,
            @Value("${crm.messaging.twilio.auth-token:}") String authToken,
            @Value("${crm.messaging.twilio.api-url:https://api.twilio.com}") String apiUrl,
            @Value("${crm.public-base-url:}") String publicBaseUrl) {
        if (accountSid.isBlank() || authToken.isBlank()) {
            return new LocalSmsSender();
        }
        String callback = publicBaseUrl.isBlank() ? "" : publicBaseUrl + SMS_STATUS_PATH;
        return new TwilioSmsSender(RestClient.builder().baseUrl(apiUrl).build(), accountSid, authToken, callback);
    }
}
