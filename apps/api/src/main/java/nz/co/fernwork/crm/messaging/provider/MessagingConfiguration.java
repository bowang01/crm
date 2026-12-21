package nz.co.fernwork.crm.messaging.provider;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.UUID;
import nz.co.fernwork.crm.messaging.spi.BroadcastEmailSender;
import nz.co.fernwork.crm.shared.mail.DeliveryException;
import nz.co.fernwork.crm.shared.mail.EmailSender;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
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
    BroadcastEmailSender broadcastEmailSender(
            @Value("${crm.messaging.postmark.server-token:}") String serverToken,
            @Value("${crm.messaging.postmark.api-url:https://api.postmarkapp.com}") String apiUrl,
            @Value("${crm.messaging.from-address:}") String fromAddress,
            @Value("${crm.messaging.postmark.broadcast-stream:}") String stream) {
        boolean local = serverToken.isBlank() && fromAddress.isBlank() && stream.isBlank();
        boolean ready = local
                || (!serverToken.isBlank()
                        && !fromAddress.isBlank()
                        && !stream.isBlank()
                        && !stream.equalsIgnoreCase("outbound"));
        var factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        factory.setReadTimeout(Duration.ofSeconds(15));
        var provider = new PostmarkEmailSender(
                RestClient.builder().baseUrl(apiUrl).requestFactory(factory).build(), serverToken, fromAddress);
        return new BroadcastEmailSender() {
            @Override
            public boolean ready() {
                return ready;
            }

            @Override
            public boolean local() {
                return local;
            }

            @Override
            public String send(Email email) {
                if (!ready) {
                    throw new DeliveryException("PROVIDER_UNAVAILABLE", false);
                }
                return local ? "local-" + UUID.randomUUID() : provider.sendBroadcast(email, stream);
            }
        };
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
