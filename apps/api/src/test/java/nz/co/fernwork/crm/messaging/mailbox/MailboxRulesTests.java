package nz.co.fernwork.crm.messaging.mailbox;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;
import nz.co.fernwork.crm.messaging.mailbox.MailboxRules.Inbound;
import nz.co.fernwork.crm.messaging.spi.FetchedMail;
import org.junit.jupiter.api.Test;

class MailboxRulesTests {

    private static final String MAILBOX = "info@acme.co.nz";

    private static FetchedMail mail(
            Optional<String> from, List<String> to, boolean spam, boolean automatic, Optional<List<String>> bounce) {
        return new FetchedMail(
                1,
                false,
                from,
                Optional.empty(),
                Optional.empty(),
                to,
                List.of(),
                Optional.empty(),
                "text",
                List.of(),
                Optional.of("<x@y>"),
                Optional.empty(),
                "",
                "",
                spam,
                automatic,
                false,
                bounce,
                Optional.empty(),
                List.of());
    }

    @Test
    void mailFromOutsideIsKept() {
        assertThat(MailboxRules.inbound(
                        mail(Optional.of("kim@example.com"), List.of(MAILBOX), false, false, Optional.empty()),
                        MAILBOX))
                .isEqualTo(Inbound.KEEP);
    }

    @Test
    void theMailboxsOwnSpamAutomaticAndSenderlessMailIsDropped() {
        assertThat(MailboxRules.inbound(mail(Optional.of(MAILBOX), List.of(), false, false, Optional.empty()), MAILBOX))
                .isEqualTo(Inbound.DROP);
        assertThat(MailboxRules.inbound(
                        mail(Optional.of("kim@example.com"), List.of(), true, false, Optional.empty()), MAILBOX))
                .isEqualTo(Inbound.DROP);
        assertThat(MailboxRules.inbound(
                        mail(Optional.of("kim@example.com"), List.of(), false, true, Optional.empty()), MAILBOX))
                .isEqualTo(Inbound.DROP);
        assertThat(MailboxRules.inbound(mail(Optional.empty(), List.of(), false, false, Optional.empty()), MAILBOX))
                .isEqualTo(Inbound.DROP);
    }

    @Test
    void aDeliveryReportIsABounceEvenThoughItIsAutomatic() {
        FetchedMail report = mail(
                Optional.of("mailer-daemon@example.com"),
                List.of(MAILBOX),
                false,
                true,
                Optional.of(List.of("<sent1@acme.co.nz>", "junk")));

        assertThat(MailboxRules.inbound(report, MAILBOX)).isEqualTo(Inbound.BOUNCE);
        assertThat(MailboxRules.reportedIds(report)).containsExactly("<sent1@acme.co.nz>");
    }

    @Test
    void sentMailCountsOnlyWhenItWentToSomebodyElse() {
        assertThat(MailboxRules.writtenByMailbox(
                        mail(Optional.of(MAILBOX), List.of("kim@example.com"), false, false, Optional.empty()),
                        MAILBOX))
                .isTrue();
        assertThat(MailboxRules.writtenByMailbox(
                        mail(Optional.of(MAILBOX), List.of(MAILBOX), false, false, Optional.empty()), MAILBOX))
                .isFalse();
    }
}
