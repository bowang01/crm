package nz.co.fernwork.crm.tenancy.auth;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.session.autoconfigure.DefaultCookieSerializerCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The crm_session cookie: only the session id, not readable by scripts, Secure in production. */
@Configuration(proxyBeanMethods = false)
class SessionCookieConfiguration {

    static final String COOKIE_NAME = "crm_session";

    @Bean
    DefaultCookieSerializerCustomizer sessionCookie(@Value("${crm.session.secure-cookie:true}") boolean secure) {
        return serializer -> {
            serializer.setCookieName(COOKIE_NAME);
            serializer.setUseHttpOnlyCookie(true);
            serializer.setSameSite("Lax");
            serializer.setUseSecureCookie(secure);
        };
    }
}
