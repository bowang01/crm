package nz.co.fernwork.crm.invoicing.invoice;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class XeroWebhookTests {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String KEY = "webhook-key";
    private static final String ORG = "c2cc9b6e-9458-4c7d-93cc-f02b81b0594f";

    private static String signature(String key, byte[] body) {
        return Base64.getEncoder().encodeToString(XeroSignature.sign(key, body));
    }

    @Test
    void aBodySignedWithTheWebhookKeyIsXerosAndAnyOtherIsNot() {
        byte[] body = "{\"events\":[],\"entropy\":\"S0m3r4Nd0mt3xt\"}".getBytes(StandardCharsets.UTF_8);

        assertThat(XeroSignature.valid(KEY, body, Optional.of(signature(KEY, body))))
                .isTrue();
        assertThat(XeroSignature.valid(KEY, body, Optional.of(signature("other-key", body))))
                .isFalse();
        assertThat(XeroSignature.valid(KEY, "{}".getBytes(StandardCharsets.UTF_8), Optional.of(signature(KEY, body))))
                .isFalse();
        assertThat(XeroSignature.valid(KEY, body, Optional.of("not base64!"))).isFalse();
        assertThat(XeroSignature.valid(KEY, body, Optional.empty())).isFalse();
    }

    @Test
    void onlyInvoiceEventsCountAndEachOrganisationOnce() {
        var root = JSON.readTree("""
                {"events": [
                  {"eventCategory": "INVOICE", "eventType": "UPDATE", "tenantId": "%1$s", "resourceId": "a"},
                  {"eventCategory": "INVOICE", "eventType": "CREATE", "tenantId": "%1$s", "resourceId": "b"},
                  {"eventCategory": "CONTACT", "eventType": "UPDATE", "tenantId": "11111111-2222-3333-4444-555555555555"},
                  {"eventCategory": "INVOICE", "tenantId": "not-an-id"}
                ], "firstEventSequence": 1, "lastEventSequence": 4, "entropy": "x"}
                """.formatted(ORG));

        assertThat(XeroWebhookService.organisationsWithInvoiceEvents(root)).containsExactly(ORG);
    }

    @Test
    void theIntentToReceiveCheckNamesNoOrganisation() {
        var root = JSON.readTree("{\"events\": [], \"lastEventSequence\": 0, \"firstEventSequence\": 0}");

        assertThat(XeroWebhookService.organisationsWithInvoiceEvents(root)).isEmpty();
    }

    @Test
    void theEventsOfOneMinuteLeadToOneSyncJustAfterThatMinute() {
        UUID tenant = UUID.randomUUID();
        Instant early = Instant.parse("2026-12-25T02:10:03Z");
        Instant late = Instant.parse("2026-12-25T02:10:59Z");
        Instant next = Instant.parse("2026-12-25T02:11:00Z");

        assertThat(InvoiceSyncJob.burstJobId(tenant, early)).isEqualTo(InvoiceSyncJob.burstJobId(tenant, late));
        assertThat(InvoiceSyncJob.burstJobId(tenant, next)).isNotEqualTo(InvoiceSyncJob.burstJobId(tenant, late));
        assertThat(InvoiceSyncJob.burstJobId(UUID.randomUUID(), early))
                .isNotEqualTo(InvoiceSyncJob.burstJobId(tenant, early));
        assertThat(InvoiceSyncJob.burstEnds(early)).isEqualTo(Instant.parse("2026-12-25T02:11:05Z"));
    }
}
