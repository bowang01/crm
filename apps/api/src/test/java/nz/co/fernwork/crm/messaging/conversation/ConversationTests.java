package nz.co.fernwork.crm.messaging.conversation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.messaging.spi.InboxConversationService.Link;
import nz.co.fernwork.crm.messaging.spi.Mailbox;
import nz.co.fernwork.crm.shared.web.CrmException;
import org.junit.jupiter.api.Test;

class ConversationTests {

    private static final Instant MONDAY = Instant.parse("2026-12-21T01:00:00Z");

    private static Conversation started() {
        return Conversation.start(
                Mailbox.SHARED, "Aroha@Example.co.nz", Optional.empty(), Optional.of("Kitchen quote"), MONDAY);
    }

    @Test
    void aConversationIsLinkedOnce() {
        Conversation conversation = started();
        UUID customer = UUID.randomUUID();
        UUID owner = UUID.randomUUID();

        conversation.link(
                customer,
                Optional.of(UUID.randomUUID()),
                Optional.empty(),
                Optional.of(owner),
                Optional.empty(),
                Optional.empty(),
                MONDAY);

        assertThat(conversation.isLinked()).isTrue();
        assertThat(conversation.getOwnerId()).contains(owner);
        assertThatThrownBy(() -> conversation.link(
                        UUID.randomUUID(),
                        Optional.empty(),
                        Optional.empty(),
                        Optional.empty(),
                        Optional.empty(),
                        Optional.empty(),
                        MONDAY))
                .isInstanceOf(CrmException.class);
        assertThat(conversation.getCustomerId()).contains(customer);
    }

    @Test
    void theNewestTimeIsKeptAndTheFirstNameThatComes() {
        Conversation conversation = started();

        conversation.messageAt(MONDAY.plusSeconds(60), Optional.of("  Aroha Ngata "));
        conversation.messageAt(MONDAY.minusSeconds(60), Optional.of("Someone Else"));

        assertThat(conversation.getLastMessageAt()).isEqualTo(MONDAY.plusSeconds(60));
        assertThat(conversation.getOutsideName()).contains("Aroha Ngata");
    }

    @Test
    void theOutsideAddressIsComparedIgnoringCase() {
        Conversation conversation = started();

        assertThat(conversation.isWith(" aroha@example.CO.NZ ")).isTrue();
        assertThat(conversation.isWith("someone@example.co.nz")).isFalse();
    }

    @Test
    void aReplyIsSentFromTheLeadElseTheProjectElseTheCustomer() {
        UUID customer = UUID.randomUUID();
        UUID lead = UUID.randomUUID();
        UUID project = UUID.randomUUID();

        Link onWonLead =
                new Link(customer, Optional.of(lead), Optional.of(project), Optional.empty(), Optional.empty());
        Link onProject = new Link(customer, Optional.empty(), Optional.of(project), Optional.empty(), Optional.empty());
        Link onCustomer = new Link(customer, Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty());

        assertThat(onWonLead.subject().leadId()).contains(lead);
        assertThat(onProject.subject().projectId()).contains(project);
        assertThat(onCustomer.subject().customerId()).contains(customer);
    }
}
