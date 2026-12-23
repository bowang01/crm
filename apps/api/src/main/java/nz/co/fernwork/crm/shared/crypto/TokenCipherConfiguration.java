package nz.co.fernwork.crm.shared.crypto;

import java.util.Base64;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;

/**
 * The key comes from the environment (crm.integrations.token-key), never from Git or the database. With no key
 * and no client id of any outside service on a development machine (dev or test profile, where the Local
 * clients are used) a fixed key is used; anywhere else, no key means nobody can connect.
 */
@Configuration(proxyBeanMethods = false)
class TokenCipherConfiguration {

    /** Only ever used when no outside service is configured on a development machine, so it protects nothing real. */
    private static final String LOCAL_ONLY_KEY =
            Base64.getEncoder().encodeToString("local-development-key-not-secret".getBytes());

    @Bean
    TokenCipher tokenCipher(
            @Value("${crm.integrations.token-key:}") String key,
            @Value("${crm.integrations.microsoft.client-id:}") String microsoftClientId,
            @Value("${crm.integrations.xero.client-id:}") String xeroClientId,
            @Value("${crm.integrations.meta.app-id:}") String metaAppId,
            Environment environment) {
        if (!key.isBlank()) {
            return TokenCipher.withKey(key);
        }
        boolean developmentOnly = microsoftClientId.isBlank()
                && xeroClientId.isBlank()
                && metaAppId.isBlank()
                && environment.acceptsProfiles(Profiles.of("dev", "test"));
        return developmentOnly ? TokenCipher.withKey(LOCAL_ONLY_KEY) : TokenCipher.unavailable();
    }
}
