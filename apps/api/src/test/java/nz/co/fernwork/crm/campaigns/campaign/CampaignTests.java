package nz.co.fernwork.crm.campaigns.campaign;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CampaignTests {
    private static final ZoneId AUCKLAND = ZoneId.of("Pacific/Auckland");

    @Test
    void monthlyRepeatsReturnToTheOriginalDayAfterAShortMonth() {
        Instant first = at("2027-01-31T09:00");
        assertThat(CampaignRepeat.MONTHLY.next(first, first, AUCKLAND)).contains(at("2027-02-28T09:00"));
        assertThat(CampaignRepeat.MONTHLY.next(first, at("2027-03-01T00:00"), AUCKLAND))
                .contains(at("2027-03-31T09:00"));
    }

    @Test
    void weeklyRepeatsKeepTheOriginalWallTimeAfterADaylightSavingGap() {
        Instant first = at("2026-09-20T02:30");
        assertThat(CampaignRepeat.WEEKLY.next(first, first, AUCKLAND)).contains(at("2026-09-27T03:30"));
        assertThat(CampaignRepeat.WEEKLY.next(first, at("2026-09-27T09:00"), AUCKLAND))
                .contains(at("2026-10-04T02:30"));
    }

    @Test
    void aDeliveryWebhookCanResolveAnUncertainAttemptWithoutUndoingALaterBounce() {
        Instant now = at("2026-12-21T09:00");
        var recipient = new CampaignRecipient(
                UUID.randomUUID(), UUID.randomUUID(), now, Optional.empty(), "fixture@example.invalid");
        recipient.attempt(now);
        recipient.fail("DELIVERY_UNKNOWN");
        recipient.delivery("fixture-id", CampaignRecipientStatus.DELIVERED, now);
        assertThat(recipient.status()).isEqualTo(CampaignRecipientStatus.DELIVERED);
        recipient.delivery("fixture-id", CampaignRecipientStatus.BOUNCED, now);
        recipient.delivery("fixture-id", CampaignRecipientStatus.DELIVERED, now);
        assertThat(recipient.status()).isEqualTo(CampaignRecipientStatus.BOUNCED);
        assertThat(recipient.complaint("another-id", now)).isFalse();
        assertThat(recipient.complaint("fixture-id", now)).isTrue();
        assertThat(recipient.complaint("fixture-id", now)).isFalse();
    }

    @Test
    void substitutionsDoNotInterpretPlaceholdersInNames() {
        assertThat(CampaignEmail.fill("Hi {name}, from {business}", "$5 {business}", "Fernwork"))
                .isEqualTo("Hi $5 {business}, from Fernwork");
    }

    private static Instant at(String local) {
        return ZonedDateTime.parse(
                        local + "[Pacific/Auckland]",
                        java.time.format.DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm'['VV']'"))
                .toInstant();
    }
}
