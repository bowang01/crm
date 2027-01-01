package nz.co.fernwork.crm.tenancy.member;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.mail.EmailSender;
import org.junit.jupiter.api.Test;

class InvitationMailerTests {

    private static final MemberInvitationService.Invitation INVITATION = new MemberInvitationService.Invitation(
            UUID.randomUUID(), "aroha@example.nz", "Aroha", "Kauri Decks", "Mere", Optional.of("tok"));

    /** Records what it was given; delivers or not, fails or not, as told. */
    private static final class FakeSender implements EmailSender {
        private final boolean delivers;
        private final boolean fails;
        final List<OutgoingEmail> sent = new ArrayList<>();

        FakeSender(boolean delivers, boolean fails) {
            this.delivers = delivers;
            this.fails = fails;
        }

        @Override
        public String send(OutgoingEmail email) {
            if (fails) {
                throw new IllegalStateException("refused");
            }
            sent.add(email);
            return "id";
        }

        @Override
        public boolean delivers() {
            return delivers;
        }
    }

    @Test
    void anEmailHandedToARealProviderIsSent() {
        FakeSender sender = new FakeSender(true, false);

        assertThat(new InvitationMailer(sender, "https://crm.example.nz/").send(INVITATION))
                .isTrue();
        assertThat(sender.sent).singleElement().satisfies(email -> {
            assertThat(email.to()).isEqualTo("aroha@example.nz");
            assertThat(email.fromName()).isEqualTo("Kauri Decks");
            assertThat(email.body()).contains("https://crm.example.nz/account-setup#tok");
        });
    }

    @Test
    void withoutAProviderNothingCountsAsSent() {
        FakeSender sender = new FakeSender(false, false);

        assertThat(new InvitationMailer(sender, "https://crm.example.nz").send(INVITATION))
                .isFalse();
        assertThat(sender.sent).isEmpty();
    }

    @Test
    void withoutAPublicAddressOrWhenRefusedTheEmailIsNotSent() {
        assertThat(new InvitationMailer(new FakeSender(true, false), " ").send(INVITATION))
                .isFalse();
        assertThat(new InvitationMailer(new FakeSender(true, true), "https://crm.example.nz").send(INVITATION))
                .isFalse();
    }
}
