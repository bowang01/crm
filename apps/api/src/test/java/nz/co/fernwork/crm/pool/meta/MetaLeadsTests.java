package nz.co.fernwork.crm.pool.meta;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import nz.co.fernwork.crm.pool.PlatformLead;
import nz.co.fernwork.crm.pool.meta.provider.MetaClient.Field;
import nz.co.fernwork.crm.pool.meta.provider.MetaClient.MetaLead;
import nz.co.fernwork.crm.pool.meta.provider.MetaException;
import org.junit.jupiter.api.Test;

class MetaLeadsTests {

    @Test
    void theStandardQuestionsBecomeTheFieldsAndTheBusinessesOwnTheMessage() {
        PlatformLead.Sent sent = MetaLeads.toSent(new MetaLead(
                "123",
                Optional.of("456"),
                Optional.of("ig"),
                List.of(
                        new Field("full_name", List.of("Aroha Smith")),
                        new Field("email", List.of("aroha@example.co.nz")),
                        new Field("phone_number", List.of("+64211234567")),
                        new Field("what_do_you_need?", List.of("Deck", "Fence")))));

        assertThat(sent.externalId()).isEqualTo("meta:123");
        assertThat(sent.name()).contains("Aroha Smith");
        assertThat(sent.email()).contains("aroha@example.co.nz");
        assertThat(sent.phone()).contains("+64211234567");
        assertThat(sent.answers()).containsExactly("What do you need?: Deck, Fence");
        assertThat(sent.detail()).isEqualTo("Instagram");
    }

    @Test
    void onlyALeadMetaMarksAsInstagramCountsAsInstagram() {
        assertThat(MetaLeads.fromInstagram(new MetaLead("1", Optional.empty(), Optional.of(" IG "), List.of())))
                .isTrue();
        assertThat(MetaLeads.fromInstagram(new MetaLead("1", Optional.empty(), Optional.of("fb"), List.of())))
                .isFalse();
        assertThat(MetaLeads.fromInstagram(new MetaLead("1", Optional.empty(), Optional.empty(), List.of())))
                .isFalse();
    }

    @Test
    void firstAndLastNameStandInAndALeadWithoutPlatformIsFromFacebook() {
        PlatformLead.Sent sent = MetaLeads.toSent(new MetaLead(
                "9",
                Optional.empty(),
                Optional.empty(),
                List.of(
                        new Field("first_name", List.of("Aroha")),
                        new Field("last_name", List.of("Smith")),
                        new Field("work_email", List.of("a@kauri.nz")))));

        assertThat(sent.name()).contains("Aroha Smith");
        assertThat(sent.email()).contains("a@kauri.nz");
        assertThat(sent.detail()).isEqualTo("Facebook");
    }

    @Test
    void onlyTheSignatureOfTheAppSecretOverTheExactBodyIsValid() {
        byte[] body = "{\"object\":\"page\"}".getBytes(StandardCharsets.UTF_8);
        String good = "sha256=" + HexFormat.of().formatHex(MetaSignature.sign("secret", body));

        assertThat(MetaSignature.valid("secret", body, Optional.of(good))).isTrue();
        assertThat(MetaSignature.valid(
                        "secret", body, Optional.of(good.toUpperCase().replace("SHA256", "sha256"))))
                .isTrue();
        assertThat(MetaSignature.valid("other", body, Optional.of(good))).isFalse();
        assertThat(MetaSignature.valid("secret", "{}".getBytes(StandardCharsets.UTF_8), Optional.of(good)))
                .isFalse();
        assertThat(MetaSignature.valid("secret", body, Optional.of("sha256=zz")))
                .isFalse();
        assertThat(MetaSignature.valid("secret", body, Optional.empty())).isFalse();
    }

    @Test
    void graphErrorsNeedANewConnectionPassOrAreRefused() {
        assertThat(MetaException.classify(400, 190)).isEqualTo(MetaException.AUTH);
        assertThat(MetaException.classify(403, 200)).isEqualTo(MetaException.AUTH);
        assertThat(MetaException.classify(400, 17)).isEqualTo(MetaException.UNAVAILABLE);
        assertThat(MetaException.classify(503, 0)).isEqualTo(MetaException.UNAVAILABLE);
        assertThat(MetaException.classify(400, 100)).isEqualTo(MetaException.REJECTED);
    }
}
