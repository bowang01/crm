package nz.co.fernwork.crm.pool.meta.provider;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * Chooses Meta when its app is configured. Without it, only a development machine gets the stand-in that pretends;
 * any other server refuses to connect (docs/adr/0013-lead-ad-intake.md). Settings come from environment variables
 * (CRM_INTEGRATIONS_META_APP_ID, ..._APP_SECRET, ..._VERIFY_TOKEN), never from Git or the database.
 */
@Configuration(proxyBeanMethods = false)
class MetaConfiguration {

    private static boolean development(Environment environment) {
        return environment.acceptsProfiles(Profiles.of("dev", "test"));
    }

    @Bean
    MetaClient metaClient(
            @Value("${crm.integrations.meta.app-id:}") String appId,
            @Value("${crm.integrations.meta.app-secret:}") String appSecret,
            @Value("${crm.integrations.meta.graph-version:v24.0}") String graphVersion,
            @Value("${crm.integrations.meta.scopes:pages_show_list,pages_read_engagement,pages_manage_metadata,"
                            + "pages_manage_ads,leads_retrieval}")
                    String scopes,
            Environment environment) {
        if (appId.isBlank() || appSecret.isBlank()) {
            return development(environment) ? new LocalMetaClient() : new UnavailableMetaClient();
        }
        var factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        factory.setReadTimeout(Duration.ofSeconds(20));
        return new RealMetaClient(
                RestClient.builder()
                        .baseUrl("https://graph.facebook.com/" + graphVersion)
                        .requestFactory(factory)
                        // Without it the Graph API answers JSON as text/javascript, which no converter reads
                        .defaultHeader(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE)
                        .build(),
                "https://www.facebook.com/" + graphVersion + "/dialog/oauth",
                appId,
                appSecret,
                scopes);
    }

    @Bean
    MetaWebhookSecrets metaWebhookSecrets(
            @Value("${crm.integrations.meta.app-id:}") String appId,
            @Value("${crm.integrations.meta.app-secret:}") String appSecret,
            @Value("${crm.integrations.meta.verify-token:}") String verifyToken,
            Environment environment) {
        if (appId.isBlank() && appSecret.isBlank() && development(environment)) {
            return new MetaWebhookSecrets(
                    Optional.of(MetaWebhookSecrets.LOCAL_APP_SECRET),
                    Optional.of(MetaWebhookSecrets.LOCAL_VERIFY_TOKEN));
        }
        return new MetaWebhookSecrets(
                Optional.of(appSecret.strip()).filter(text -> !text.isEmpty()),
                Optional.of(verifyToken.strip()).filter(text -> !text.isEmpty()));
    }
}
