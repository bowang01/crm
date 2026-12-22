package nz.co.fernwork.crm.sales.customer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.junit.jupiter.api.Test;

class CustomerTests {

    private static final CustomerDetails DETAILS = new CustomerDetails(
            "Mere",
            Optional.empty(),
            Optional.empty(),
            Optional.empty(),
            Optional.empty(),
            Optional.empty(),
            Optional.empty(),
            Optional.empty(),
            Optional.empty(),
            Optional.empty(),
            Optional.empty(),
            Optional.empty());

    @Test
    void aCustomerWithoutAnOwnerIsEnquiryOnlyAndHasNoStatus() {
        Customer customer = Customer.create(DETAILS, Optional.of(UUID.randomUUID()), Optional.empty(), false);

        assertThat(customer.getOwnerId()).isEmpty();
        assertThatThrownBy(() -> customer.moveToStage(UUID.randomUUID())).isInstanceOf(CrmException.class);
    }

    @Test
    void theFirstOwnerBringsTheNewCustomerStatusOnce() {
        Customer customer = Customer.create(DETAILS, Optional.of(UUID.randomUUID()), Optional.empty(), false);
        UUID owner = UUID.randomUUID();
        UUID team = UUID.randomUUID();

        customer.takeFirstOwner(owner, Optional.of(team), UUID.randomUUID());

        assertThat(customer.getOwnerId()).contains(owner);
        assertThat(customer.getTeamId()).contains(team);
        assertThatThrownBy(() -> customer.takeFirstOwner(UUID.randomUUID(), Optional.empty(), UUID.randomUUID()))
                .isInstanceOf(CrmException.class);
    }

    @Test
    void handingOverNeedsAnOwnerAndANewOne() {
        Customer enquiry = Customer.create(DETAILS, Optional.of(UUID.randomUUID()), Optional.empty(), false);
        Customer owned = Customer.create(DETAILS, Optional.of(UUID.randomUUID()), Optional.empty(), false);
        UUID owner = UUID.randomUUID();
        UUID next = UUID.randomUUID();
        UUID team = UUID.randomUUID();
        owned.takeFirstOwner(owner, Optional.empty(), UUID.randomUUID());

        assertThatThrownBy(() -> enquiry.handOver(next, Optional.empty())).isInstanceOf(CrmException.class);
        assertThatThrownBy(() -> owned.handOver(owner, Optional.empty())).isInstanceOf(CrmException.class);
        owned.handOver(next, Optional.of(team));

        assertThat(owned.getOwnerId()).contains(next);
        assertThat(owned.getTeamId()).contains(team);
    }

    @Test
    void openWorkKeepsTheCustomer() {
        Customer customer = Customer.create(DETAILS, Optional.of(UUID.randomUUID()), Optional.empty(), false);
        Instant now = Instant.parse("2026-12-19T00:00:00Z");

        assertThatThrownBy(() -> customer.delete(true, now))
                .isInstanceOfSatisfying(
                        CrmException.class,
                        error -> assertThat(error.code()).isEqualTo(ErrorCode.CUSTOMER_HAS_OPEN_WORK));
        assertThat(customer.getDeletedAt()).isEmpty();
        customer.delete(false, now);
        assertThat(customer.getDeletedAt()).contains(now);
    }

    @Test
    void onlyAPendingNoticeCanBeMarkedAsGiven() {
        Customer thirdParty = Customer.create(DETAILS, Optional.of(UUID.randomUUID()), Optional.empty(), true);
        Customer direct = Customer.create(DETAILS, Optional.of(UUID.randomUUID()), Optional.empty(), false);

        thirdParty.markPrivacyNotified(Instant.parse("2026-12-19T00:00:00Z"));

        assertThatThrownBy(() -> thirdParty.markPrivacyNotified(Instant.now())).isInstanceOf(CrmException.class);
        assertThatThrownBy(() -> direct.markPrivacyNotified(Instant.now())).isInstanceOf(CrmException.class);
    }

    @Test
    void theFormCannotUndoAnUnsubscribeButAMemberCan() {
        Customer customer = Customer.create(DETAILS, Optional.of(UUID.randomUUID()), Optional.empty(), false);
        assertThat(customer.consentFromForm(MarketingChannel.EMAIL)).isTrue();
        assertThat(customer.recordConsent(MarketingChannel.EMAIL, MarketingConsent.UNSUBSCRIBED))
                .isTrue();

        assertThat(customer.consentFromForm(MarketingChannel.EMAIL)).isFalse();
        assertThat(customer.consentFor(MarketingChannel.EMAIL)).contains(MarketingConsent.UNSUBSCRIBED);
        assertThat(customer.recordConsent(MarketingChannel.EMAIL, MarketingConsent.UNSUBSCRIBED))
                .isFalse();
        assertThat(customer.recordConsent(MarketingChannel.EMAIL, MarketingConsent.SUBSCRIBED))
                .isTrue();
        assertThat(customer.consentFor(MarketingChannel.SMS)).isEmpty();
    }
}
