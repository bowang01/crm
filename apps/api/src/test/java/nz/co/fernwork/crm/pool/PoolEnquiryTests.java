package nz.co.fernwork.crm.pool;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;
import nz.co.fernwork.crm.pool.PoolEnquiry.Received;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.junit.jupiter.api.Test;

class PoolEnquiryTests {

    private static final Instant NOW = Instant.parse("2026-12-20T01:00:00Z");

    @Test
    void aNewEnquiryIsOpen() {
        PoolEnquiry enquiry = enquiry("a@example.com", null);

        assertThat(enquiry.getStatus()).isEqualTo(PoolEnquiryStatus.OPEN);
        assertThat(enquiry.getLeadId()).isEmpty();
    }

    @Test
    void anEnquiryNeedsAnEmailOrAPhone() {
        assertThatThrownBy(() -> enquiry(null, null))
                .isInstanceOfSatisfying(
                        CrmException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.VALIDATION_FAILED));
        assertThat(enquiry(null, "021 555 1234").getStatus()).isEqualTo(PoolEnquiryStatus.OPEN);
    }

    @Test
    void takingAnOpenEnquiryLinksTheLead() {
        PoolEnquiry enquiry = enquiry("a@example.com", null);
        UUID lead = UUID.randomUUID();

        enquiry.take(lead, UUID.randomUUID(), NOW);

        assertThat(enquiry.getStatus()).isEqualTo(PoolEnquiryStatus.TAKEN);
        assertThat(enquiry.getLeadId()).contains(lead);
    }

    @Test
    void anEnquiryThatWasTakenOrDiscardedCannotBeHandledAgain() {
        PoolEnquiry taken = enquiry("a@example.com", null);
        taken.take(UUID.randomUUID(), UUID.randomUUID(), NOW);
        PoolEnquiry discarded = enquiry("b@example.com", null);
        discarded.discard(UUID.randomUUID(), NOW);

        for (PoolEnquiry done : new PoolEnquiry[] {taken, discarded}) {
            assertThatThrownBy(() -> done.take(UUID.randomUUID(), UUID.randomUUID(), NOW))
                    .isInstanceOfSatisfying(
                            CrmException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.CONFLICT));
            assertThatThrownBy(() -> done.discard(UUID.randomUUID(), NOW))
                    .isInstanceOfSatisfying(
                            CrmException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.CONFLICT));
        }
        assertThat(discarded.getStatus()).isEqualTo(PoolEnquiryStatus.DISCARDED);
        assertThat(discarded.getLeadId()).isEmpty();
    }

    @Test
    void aTickedConsentCountsOnlyForAContactThatWasSent() {
        PoolEnquiry enquiry = new PoolEnquiry(new Received(
                UUID.randomUUID(),
                null,
                null,
                "Aroha",
                null,
                "021 555 0100",
                null,
                null,
                PoolPrivacyNotice.NOT_REQUIRED,
                true,
                true,
                null,
                null));

        assertThat(enquiry.isConsentEmail()).isFalse();
        assertThat(enquiry.isConsentSms()).isTrue();
    }

    private static PoolEnquiry enquiry(String email, String phone) {
        return new PoolEnquiry(new Received(
                UUID.randomUUID(),
                null,
                null,
                "Aroha",
                null,
                phone,
                email,
                null,
                PoolPrivacyNotice.NOT_REQUIRED,
                false,
                false,
                null,
                null));
    }

    @Test
    void aLeadFromTheEnquiryIsNamedAfterItsDetailElseThePerson() {
        assertThat(PoolLeadNames.of("  Deck 4 x 6 m  ", "Aroha")).isEqualTo("Deck 4 x 6 m");
        assertThat(PoolLeadNames.of(null, " Aroha Ngata ")).isEqualTo("Enquiry from Aroha Ngata");
        assertThat(PoolLeadNames.of("   ", "Aroha")).isEqualTo("Enquiry from Aroha");
        assertThat(PoolLeadNames.of("x".repeat(250), "Aroha")).hasSize(PoolLeadNames.MAX_LENGTH);
    }
}
