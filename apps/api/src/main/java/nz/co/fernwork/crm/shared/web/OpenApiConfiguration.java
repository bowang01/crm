package nz.co.fernwork.crm.shared.web;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.servers.Server;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class OpenApiConfiguration {

    /**
     * Title and version of the OpenAPI description. The server URL is relative, so the generated
     * frontend client calls the same origin it is served from.
     */
    @Bean
    OpenAPI crmOpenApi() {
        return new OpenAPI()
                .info(new Info().title("Fernwork CRM API").version("v1"))
                .servers(List.of(new Server().url("/")));
    }
}
