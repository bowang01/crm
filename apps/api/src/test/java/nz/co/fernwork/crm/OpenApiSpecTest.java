package nz.co.fernwork.crm;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Writes the OpenAPI description to openapi/crm-api.json, which the frontend client is generated
 * from. CI fails when the committed file differs from the one this test writes.
 */
@IntegrationTest
class OpenApiSpecTest {

    private static final Path SPEC_FILE = Path.of("openapi", "crm-api.json");

    @Autowired
    MockMvc mockMvc;

    @Test
    void writesOpenApiSpec() throws Exception {
        String spec = mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);

        Files.createDirectories(SPEC_FILE.getParent());
        Files.writeString(SPEC_FILE, spec.strip() + "\n", StandardCharsets.UTF_8);
    }
}
