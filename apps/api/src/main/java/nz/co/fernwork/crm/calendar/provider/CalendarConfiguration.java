package nz.co.fernwork.crm.calendar.provider;

import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * Chooses Microsoft when its app is configured. Without it, only a development machine gets the stand-in that
 * pretends; any other server refuses to connect (docs/adr/0009). The settings come from environment variables,
 * never the database.
 */
@Configuration(proxyBeanMethods = false)
class CalendarConfiguration {

    @Bean
    CalendarClient calendarClient(
            @Value("${crm.integrations.microsoft.client-id:}") String clientId,
            @Value("${crm.integrations.microsoft.client-secret:}") String clientSecret,
            @Value("${crm.integrations.microsoft.login-url:https://login.microsoftonline.com/common/oauth2/v2.0}")
                    String loginUrl,
            @Value("${crm.integrations.microsoft.graph-url:https://graph.microsoft.com/v1.0}") String graphUrl,
            Environment environment) {
        if (clientId.isBlank() || clientSecret.isBlank()) {
            return environment.acceptsProfiles(Profiles.of("dev", "test"))
                    ? new LocalCalendarClient()
                    : new UnavailableCalendarClient();
        }
        var factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        factory.setReadTimeout(Duration.ofSeconds(15));
        return new MicrosoftCalendarClient(
                RestClient.builder()
                        .baseUrl(loginUrl + "/token")
                        .requestFactory(factory)
                        .build(),
                RestClient.builder().baseUrl(graphUrl).requestFactory(factory).build(),
                loginUrl + "/authorize",
                clientId,
                clientSecret);
    }
}
