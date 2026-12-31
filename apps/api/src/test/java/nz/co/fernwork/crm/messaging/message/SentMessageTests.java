package nz.co.fernwork.crm.messaging.message;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.web.CrmException;
import org.junit.jupiter.api.Test;

class SentMessageTests {

    private static SentMessage unlinkedReply() {
        return SentMessage.queueInConversation(
                UUID.randomUUID(),
                Optional.empty(),
                "kim@example.com",
                "Re: Roof",
                "Thanks Kim",
                Optional.empty(),
                Optional.empty(),
                UUID.randomUUID(),
                "<a@crm.example>");
    }

    @Test
    void aReplyWithoutARecordWaitsForItsConversation() {
        SentMessage message = unlinkedReply();

        assertThat(message.getCustomerId()).isEmpty();
        assertThat(message.getConversationId()).isPresent();
        assertThat(message.activityText()).isEqualTo("Re: Roof\n\nThanks Kim");
    }

    @Test
    void aReplyIsFiledOnItsRecordOnce() {
        SentMessage message = unlinkedReply();
        UUID customer = UUID.randomUUID();
        UUID lead = UUID.randomUUID();

        message.fileOn(customer, Optional.of(lead), Optional.empty(), UUID.randomUUID());

        assertThat(message.getCustomerId()).contains(customer);
        assertThat(message.getLeadId()).contains(lead);
        assertThatThrownBy(() -> message.fileOn(customer, Optional.empty(), Optional.empty(), UUID.randomUUID()))
                .isInstanceOf(CrmException.class);
    }
}
