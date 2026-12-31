package nz.co.fernwork.crm.invoicing.provider;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * Chooses Xero when its app is configured. Without it, only a development machine gets the stand-in that
 * pretends; any other server refuses to connect (docs/adr/0009). Settings come from environment variables.
 */
@Configuration(proxyBeanMethods = false)
class XeroConfiguration {

    @Bean
    XeroClient xeroClient(
            @Value("${crm.integrations.xero.client-id:}") String clientId,
            @Value("${crm.integrations.xero.client-secret:}") String clientSecret,
            @Value(
                            "${crm.integrations.xero.scopes:offline_access accounting.invoices accounting.contacts accounting.settings.read accounting.payments}")
                    String scopes,
            @Value("${crm.integrations.xero.authorize-url:https://login.xero.com/identity/connect/authorize}")
                    String authorizeUrl,
            @Value("${crm.integrations.xero.token-url:https://identity.xero.com/connect/token}") String tokenUrl,
            @Value("${crm.integrations.xero.api-url:https://api.xero.com/api.xro/2.0}") String apiUrl,
            Environment environment) {
        if (clientId.isBlank() || clientSecret.isBlank()) {
            return environment.acceptsProfiles(Profiles.of("dev", "test"))
                    ? new LocalXeroClient()
                    : new UnavailableXeroClient();
        }
        var factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        factory.setReadTimeout(Duration.ofSeconds(20));
        return new RealXeroClient(
                RestClient.builder().baseUrl(tokenUrl).requestFactory(factory).build(),
                RestClient.builder().baseUrl(apiUrl).requestFactory(factory).build(),
                authorizeUrl,
                clientId,
                clientSecret,
                scopes);
    }

    @Bean
    XeroWebhookKey xeroWebhookKey(
            @Value("${crm.integrations.xero.client-id:}") String clientId,
            @Value("${crm.integrations.xero.webhook-key:}") String webhookKey,
            Environment environment) {
        if (clientId.isBlank() && webhookKey.isBlank() && environment.acceptsProfiles(Profiles.of("dev", "test"))) {
            return new XeroWebhookKey(Optional.of(XeroWebhookKey.LOCAL_KEY));
        }
        return new XeroWebhookKey(Optional.of(webhookKey.strip()).filter(text -> !text.isEmpty()));
    }
}
