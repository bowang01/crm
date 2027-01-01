package nz.co.fernwork.crm.tenancy.member;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Optional;
import org.junit.jupiter.api.Test;

class InvitationEmailTests {

    private static final String BASE = "https://crm.example.nz";

    @Test
    void aNewPersonGetsTheSetUpLinkWithTheTokenAfterTheHash() {
        InvitationEmail email = InvitationEmail.of("Aroha", "Kauri Decks", "Mere Smith", BASE, Optional.of("tok-123"));

        assertThat(email.subject()).isEqualTo("You're invited to Kauri Decks");
        assertThat(email.body())
                .startsWith("Hi Aroha,")
                .contains("Mere Smith at Kauri Decks has invited you")
                .contains("https://crm.example.nz/account-setup#tok-123")
                .doesNotContain("/sign-in");
    }

    @Test
    void somebodyWhoAlreadySignsInGetsTheSignInAddressAndNoLink() {
        InvitationEmail email = InvitationEmail.of("Aroha", "Kauri Decks", "Mere Smith", BASE, Optional.empty());

        assertThat(email.subject()).isEqualTo("You've been added to Kauri Decks");
        assertThat(email.body()).contains("https://crm.example.nz/sign-in").doesNotContain("account-setup");
    }

    @Test
    void withoutAnInviterNameTheBusinessInvites() {
        InvitationEmail email = InvitationEmail.of("Aroha", "Kauri Decks", " ", BASE, Optional.of("t"));

        assertThat(email.body())
                .contains("Kauri Decks has invited you")
                .contains("If you have questions, contact Kauri Decks.");
    }

    @Test
    void theEmailSaysItIsNotMonitoredAndWhomToAsk() {
        InvitationEmail email = InvitationEmail.of("Aroha", "Kauri Decks", "Mere Smith", BASE, Optional.of("t"));

        String footer = "This email is not monitored. If you have questions, contact the person who invited you.";
        assertThat(email.body()).endsWith(footer + "\n");
        assertThat(email.html()).contains(footer);
    }

    @Test
    void theHtmlLinkIsAButtonWhoseAddressIsNotShown() {
        InvitationEmail email = InvitationEmail.of("Aroha", "Kauri Decks", "Mere Smith", BASE, Optional.of("tok-123"));

        assertThat(email.html())
                .contains("href=\"https://crm.example.nz/account-setup#tok-123\"")
                .contains(">Choose your password</a>");
        // The address appears only inside the href, never as text
        assertThat(email.html().split("https://crm.example.nz", -1)).hasSize(2);
    }

    @Test
    void namesAreEscapedInTheHtml() {
        InvitationEmail email = InvitationEmail.of("<b>Aroha</b>", "Kauri & Sons", "Mere", BASE, Optional.empty());

        assertThat(email.html())
                .contains("Hi &lt;b&gt;Aroha&lt;/b&gt;,")
                .contains("Kauri &amp; Sons")
                .doesNotContain("<b>Aroha</b>")
                .contains(">Sign in</a>");
    }
}
