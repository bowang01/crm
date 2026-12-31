package nz.co.fernwork.crm.pool.google;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;
import nz.co.fernwork.crm.pool.PlatformLead;
import nz.co.fernwork.crm.pool.google.dto.GoogleLeadRequest;
import nz.co.fernwork.crm.pool.google.dto.GoogleLeadRequest.Column;
import org.junit.jupiter.api.Test;

class GoogleLeadsTests {

    private static GoogleLeadRequest request(Boolean test, Column... columns) {
        return new GoogleLeadRequest("abc-1", "key", List.of(columns), 42L, 7L, test);
    }

    @Test
    void theKnownColumnsBecomeTheFieldsAndTheRestTheMessage() {
        PlatformLead.Sent sent = GoogleLeads.toSent(request(
                false,
                new Column("FULL_NAME", null, "Aroha Smith"),
                new Column("EMAIL", "User Email", "aroha@example.co.nz"),
                new Column("PHONE_NUMBER", null, "+64211234567"),
                new Column("COMPANY_NAME", null, "Kauri Ltd"),
                new Column("POSTAL_CODE", null, "7010"),
                new Column("SERVICE", "Which service?", "Deck")));

        assertThat(sent.externalId()).isEqualTo("google:abc-1");
        assertThat(sent.name()).contains("Aroha Smith");
        assertThat(sent.email()).contains("aroha@example.co.nz");
        assertThat(sent.phone()).contains("+64211234567");
        assertThat(sent.company()).contains("Kauri Ltd");
        assertThat(sent.answers()).containsExactly("Postal code: 7010", "Which service?: Deck");
        assertThat(sent.detail()).isEqualTo("Google Ads");
    }

    @Test
    void firstAndLastNameAndWorkContactsStandInForTheUsualColumns() {
        PlatformLead.Sent sent = GoogleLeads.toSent(request(
                null,
                new Column("FIRST_NAME", null, "Aroha"),
                new Column("LAST_NAME", null, "Smith"),
                new Column("WORK_EMAIL", null, "a@kauri.nz"),
                new Column("WORK_PHONE", null, "03 555 0100")));

        assertThat(sent.name()).contains("Aroha Smith");
        assertThat(sent.email()).contains("a@kauri.nz");
        assertThat(sent.phone()).contains("03 555 0100");
        assertThat(sent.answers()).isEmpty();
    }

    @Test
    void aTestLeadIsMarkedAndEmptyAnswersAreLeftOut() {
        PlatformLead.Sent sent =
                GoogleLeads.toSent(request(true, new Column("EMAIL", null, "a@b.nz"), new Column("CITY", null, "  ")));

        assertThat(sent.detail()).isEqualTo("Google Ads (test)");
        assertThat(sent.name()).isEqualTo(Optional.empty());
        assertThat(sent.answers()).isEmpty();
    }
}
