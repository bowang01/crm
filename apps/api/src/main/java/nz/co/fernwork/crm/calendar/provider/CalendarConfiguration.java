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
import tools.jackson.databind.json.JsonMapper;

/**
 * Chooses Microsoft when its app is configured. Without it, only a development machine gets the stand-in that
 * pretends; any other server refuses to connect (docs/adr/0009). The settings come from environment variables,
 * never the database.
 */
@Configuration(proxyBeanMethods = false)
class CalendarConfiguration {

    /**
     * Outlook and Google Calendar. Without the app of a provider its stand-in is used: in development the Local
     * client that only pretends, elsewhere one that refuses to connect.
     */
    @Bean
    CalendarClients calendarClients(
            @Value("${crm.integrations.microsoft.client-id:}") String microsoftClientId,
            @Value("${crm.integrations.microsoft.client-secret:}") String microsoftClientSecret,
            @Value("${crm.integrations.microsoft.login-url:https://login.microsoftonline.com/common/oauth2/v2.0}")
                    String microsoftLoginUrl,
            @Value("${crm.integrations.microsoft.graph-url:https://graph.microsoft.com/v1.0}") String graphUrl,
            @Value("${crm.integrations.google.client-id:}") String googleClientId,
            @Value("${crm.integrations.google.client-secret:}") String googleClientSecret,
            @Value("${crm.integrations.google.authorize-url:https://accounts.google.com/o/oauth2/v2/auth}")
                    String googleAuthorizeUrl,
            @Value("${crm.integrations.google.token-url:https://oauth2.googleapis.com/token}") String googleTokenUrl,
            @Value("${crm.integrations.google.calendar-url:https://www.googleapis.com/calendar/v3}")
                    String googleCalendarUrl,
            JsonMapper jsonMapper,
            Environment environment) {
        boolean development = environment.acceptsProfiles(Profiles.of("dev", "test"));
        var factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        factory.setReadTimeout(Duration.ofSeconds(15));
        CalendarClient microsoft = microsoftClientId.isBlank() || microsoftClientSecret.isBlank()
                ? standIn(CalendarProvider.MICROSOFT, development)
                : new MicrosoftCalendarClient(
                        RestClient.builder()
                                .baseUrl(microsoftLoginUrl + "/token")
                                .requestFactory(factory)
                                .build(),
                        RestClient.builder()
                                .baseUrl(graphUrl)
                                .requestFactory(factory)
                                .build(),
                        microsoftLoginUrl + "/authorize",
                        microsoftClientId,
                        microsoftClientSecret);
        CalendarClient google = googleClientId.isBlank() || googleClientSecret.isBlank()
                ? standIn(CalendarProvider.GOOGLE, development)
                : new GoogleCalendarClient(
                        RestClient.builder()
                                .baseUrl(googleTokenUrl)
                                .requestFactory(factory)
                                .build(),
                        RestClient.builder()
                                .baseUrl(googleCalendarUrl)
                                .requestFactory(factory)
                                .build(),
                        jsonMapper,
                        googleAuthorizeUrl,
                        googleClientId,
                        googleClientSecret);
        return new CalendarClients(microsoft, google);
    }

    private static CalendarClient standIn(CalendarProvider provider, boolean development) {
        return development ? new LocalCalendarClient(provider) : new UnavailableCalendarClient();
    }
}
