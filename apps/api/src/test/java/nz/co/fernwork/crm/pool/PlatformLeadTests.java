package nz.co.fernwork.crm.pool;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class PlatformLeadTests {

    private static PlatformLead.Sent sent(Optional<String> name, Optional<String> email, Optional<String> phone) {
        return new PlatformLead.Sent(
                " google:1 ", name, email, phone, Optional.empty(), List.of("City: Nelson", "  "), " Form 7 ");
    }

    @Test
    void aLeadWithoutEmailOrPhoneCannotBeTakenIn() {
        assertThat(PlatformLead.of(sent(Optional.of("Aroha"), Optional.of("  "), Optional.empty())))
                .isEmpty();
    }

    @Test
    void aLeadWithoutANameIsNamedAfterItsEmailElseItsPhone() {
        assertThat(PlatformLead.of(sent(Optional.empty(), Optional.of("a@b.nz"), Optional.of("021 1")))
                        .orElseThrow()
                        .name())
                .isEqualTo("a@b.nz");
        assertThat(PlatformLead.of(sent(Optional.of(" "), Optional.empty(), Optional.of("021 1")))
                        .orElseThrow()
                        .name())
                .isEqualTo("021 1");
    }

    @Test
    void anEmailThatDoesNotLookLikeOneIsKeptInTheMessage() {
        PlatformLead lead = PlatformLead.of(
                        sent(Optional.of("Aroha"), Optional.of("not an email"), Optional.of("021 1")))
                .orElseThrow();

        assertThat(lead.email()).isEmpty();
        assertThat(lead.message()).contains("Email: not an email\nCity: Nelson");
    }

    @Test
    void onlyABadEmailLeavesNothingToContact() {
        assertThat(PlatformLead.of(sent(Optional.of("Aroha"), Optional.of("nope"), Optional.empty())))
                .isEmpty();
    }

    @Test
    void anIdTooLongForTheColumnBecomesItsPrefixAndHash() {
        // The lead id of Google's "Send test data" has 100 characters
        String googleTest = "google:TeSter-123-ABCDEFGHIJKLMNOPQRSTUVWXYZ-abcdefghijklmnopqrstuvwxyz-0123456789-"
                + "AaBbCcDdEeFfGgHhIiJjKkLl";

        String id = PlatformLead.externalId(googleTest);

        assertThat(id).startsWith("google:#").hasSize("google:#".length() + 64);
        assertThat(PlatformLead.externalId(googleTest)).isEqualTo(id);
        assertThat(PlatformLead.externalId(googleTest + "x")).isNotEqualTo(id);
        assertThat(PlatformLead.externalId("google:short")).isEqualTo("google:short");
    }

    @Test
    void valuesAreTrimmedAndCutToTheLengthsOfThePool() {
        PlatformLead lead = PlatformLead.of(
                        sent(Optional.of(" " + "n".repeat(300)), Optional.of("a@b.nz"), Optional.empty()))
                .orElseThrow();

        assertThat(lead.externalId()).isEqualTo("google:1");
        assertThat(lead.detail()).isEqualTo("Form 7");
        assertThat(lead.name()).hasSize(PlatformLead.NAME);
        assertThat(lead.message()).contains("City: Nelson");
    }
}
