package nz.co.fernwork.crm.tenancy.auth;

import jakarta.servlet.DispatcherType;
import java.time.Clock;
import java.util.List;
import nz.co.fernwork.crm.shared.web.SecurityErrorHandler;
import nz.co.fernwork.crm.tenancy.spi.DemoTenantService;
import nz.co.fernwork.crm.tenancy.user.UserAccountService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderNotFoundException;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

/**
 * Session cookie sign-in for the single-page app (docs/architecture.md, "Session and tenant"). CSRF
 * protection with csrf.spa(): the token is in the XSRF-TOKEN cookie and comes back in X-XSRF-TOKEN.
 */
@Configuration(proxyBeanMethods = false)
class SecurityConfiguration {

    /** The public intake address of the pool (docs/adr/0006-pool-intake.md); the key is the last segment. */
    private static final String PUBLIC_INTAKE_PATH = "/api/v1/public/enquiries/*";

    /** Where the email and SMS providers report delivery (docs/adr/0007-email-sms-and-inbox.md); each request proves itself. */
    private static final String PUBLIC_MESSAGES_PATH = "/api/v1/public/messages/*";

    /** Where the mail provider posts received mail (docs/adr/0007-email-sms-and-inbox.md); the request carries its own proof. */
    private static final String PUBLIC_INBOUND_PATH = "/api/v1/public/inbound/*";

    private static final String PUBLIC_UNSUBSCRIBE_PATH = "/api/v1/public/unsubscribe";

    /**
     * Where ad platforms deliver leads (docs/adr/0013-lead-ad-intake.md): Google Ads lead forms send the intake key in
     * the body; Meta signs each delivery with the app secret and checks the address with a GET first.
     */
    private static final String PUBLIC_GOOGLE_LEADS_PATH = "/api/v1/public/google-leads";

    private static final String PUBLIC_META_WEBHOOK_PATH = "/api/v1/public/meta/webhook";
    /** Signed by Xero with the webhook key (docs/adr/0015). */
    private static final String PUBLIC_XERO_WEBHOOK_PATH = "/api/v1/public/xero/webhook";

    /** The pages of a quote link and of a review link (docs/adr/0010-delivery-wrap-up.md); the secret is in the path. */
    private static final String[] PUBLIC_LINK_PATHS = {"/api/v1/public/quotes/**", "/api/v1/public/reviews/**"};

    /**
     * Any website may post to the intake address, without credentials; every other path has no CORS
     * configuration, so browsers keep refusing other origins.
     */
    private static CorsConfigurationSource publicIntakeCors() {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(List.of("*"));
        configuration.setAllowedMethods(List.of("POST"));
        configuration.setAllowedHeaders(List.of("Content-Type"));
        configuration.setAllowCredentials(false);
        configuration.setMaxAge(3600L);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration(PUBLIC_INTAKE_PATH, configuration);
        return source;
    }

    @Bean
    SecurityContextRepository securityContextRepository() {
        return new HttpSessionSecurityContextRepository();
    }

    /** The XSRF-TOKEN cookie, readable by the app. HttpSessionService renews it at sign-in, tenant switch and sign-out. */
    @Bean
    CsrfTokenRepository csrfTokenRepository() {
        return CookieCsrfTokenRepository.withHttpOnlyFalse();
    }

    /** Passwords are checked by PasswordSignInService; this stops Spring Boot from adding a default user. */
    @Bean
    AuthenticationManager authenticationManager() {
        return authentication -> {
            throw new ProviderNotFoundException("Sign in through POST /api/v1/auth/login");
        };
    }

    @Bean
    SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            SecurityContextRepository securityContextRepository,
            CsrfTokenRepository csrfTokenRepository,
            SecurityErrorHandler securityErrorHandler,
            UserAccountService userAccountService,
            SessionService sessionService,
            DemoTenantService demoTenantService,
            Clock clock)
            throws Exception {
        http.csrf(csrf -> csrf.spa()
                        .csrfTokenRepository(csrfTokenRepository)
                        // The pool intake is called by other websites without a session (ADR 0006)
                        .ignoringRequestMatchers(
                                PUBLIC_INTAKE_PATH,
                                PUBLIC_MESSAGES_PATH,
                                PUBLIC_INBOUND_PATH,
                                PUBLIC_UNSUBSCRIBE_PATH,
                                PUBLIC_UNSUBSCRIBE_PATH + "/*",
                                PUBLIC_GOOGLE_LEADS_PATH,
                                PUBLIC_META_WEBHOOK_PATH,
                                PUBLIC_XERO_WEBHOOK_PATH)
                        .ignoringRequestMatchers(PUBLIC_LINK_PATHS))
                .cors(cors -> cors.configurationSource(publicIntakeCors()))
                .securityContext(context -> context.securityContextRepository(securityContextRepository))
                // The live inbox stream (docs/adr/0018) ends with an async dispatch, maybe after sign-out took the
                // session away; the request that opened it was authorised, so that dispatch is not checked again
                .authorizeHttpRequests(requests -> requests.dispatcherTypeMatchers(DispatcherType.ASYNC)
                        .permitAll()
                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/v1/auth/login",
                                "/api/v1/auth/account-setup",
                                "/api/v1/auth/password-reset",
                                "/api/v1/auth/password-reset/confirm",
                                // Enters the demo business; refused unless the demo is on (docs/adr/0024)
                                "/api/v1/auth/demo")
                        .permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/auth/demo")
                        .permitAll()
                        .requestMatchers(
                                HttpMethod.POST,
                                PUBLIC_INTAKE_PATH,
                                PUBLIC_MESSAGES_PATH,
                                PUBLIC_INBOUND_PATH,
                                PUBLIC_GOOGLE_LEADS_PATH,
                                PUBLIC_META_WEBHOOK_PATH,
                                PUBLIC_XERO_WEBHOOK_PATH)
                        .permitAll()
                        .requestMatchers(HttpMethod.GET, PUBLIC_META_WEBHOOK_PATH)
                        .permitAll()
                        .requestMatchers(HttpMethod.GET, PUBLIC_UNSUBSCRIBE_PATH, PUBLIC_UNSUBSCRIBE_PATH + "/*")
                        .permitAll()
                        .requestMatchers(HttpMethod.POST, PUBLIC_UNSUBSCRIBE_PATH, PUBLIC_UNSUBSCRIBE_PATH + "/*")
                        .permitAll()
                        .requestMatchers(PUBLIC_LINK_PATHS)
                        .permitAll()
                        // Empty unless the local development seed password is set (DevAccountService)
                        .requestMatchers(HttpMethod.GET, "/api/v1/dev/accounts")
                        .permitAll()
                        .requestMatchers(
                                "/actuator/**", "/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html", "/error")
                        .permitAll()
                        .anyRequest()
                        .authenticated())
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint(securityErrorHandler)
                        .accessDeniedHandler(securityErrorHandler))
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .addFilterAfter(new CsrfCookieFilter(), CsrfFilter.class)
                .addFilterAfter(
                        new SessionMemberFilter(userAccountService, sessionService, securityErrorHandler, clock),
                        AuthorizationFilter.class)
                .addFilterAfter(
                        new DemoRestrictionFilter(demoTenantService, securityErrorHandler), SessionMemberFilter.class);
        return http.build();
    }
}
