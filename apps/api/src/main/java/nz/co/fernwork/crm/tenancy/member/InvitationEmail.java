package nz.co.fernwork.crm.tenancy.member;

import java.util.Optional;
import nz.co.fernwork.crm.shared.mail.ButtonEmail;

/**
 * The text of an invitation email (docs/adr/0022-member-invitations.md): HTML with a button, and the plain text part
 * that mail apps without HTML show. A person without a password gets the set-up link; the token goes after "#", so it
 * never reaches a server or proxy log (the web app's platform/setupLink.ts builds the same link). A person who already
 * signs in gets the sign-in address. The sending address is not monitored, so the email says whom to ask.
 */
record InvitationEmail(String subject, String body, String html) {

    /** The path of the web app's set-up page. */
    static final String SETUP_PATH = "/account-setup";

    /** The path of the web app's sign-in page. */
    static final String SIGN_IN_PATH = "/sign-in";

    /**
     * @param baseUrl the public address of the web app, without a trailing slash
     * @param setupToken the set-up link's token, or empty for somebody who already has a password
     */
    static InvitationEmail of(
            String personName, String businessName, String inviterName, String baseUrl, Optional<String> setupToken) {
        boolean byName = !inviterName.isBlank();
        String who = byName ? inviterName + " at " + businessName : businessName;
        String contact = byName ? "the person who invited you" : businessName;
        String footer = "This email is not monitored. If you have questions, contact " + contact + ".";
        String greeting = "Hi " + personName + ",";
        if (setupToken.isPresent()) {
            String link = baseUrl + SETUP_PATH + "#" + setupToken.get();
            String intro = who + " has invited you to work with them in the CRM.";
            String step = "Choose your password, then sign in with this email address.";
            String expiry = "The link works once and for 7 days. If it has expired, ask for a new one.";
            return new InvitationEmail(
                    "You're invited to " + businessName,
                    greeting + "\n\n" + intro + "\n\n" + step + "\n" + link + "\n\n" + expiry + "\n\n" + footer + "\n",
                    html(greeting, intro, step, "Choose your password", link, expiry, footer));
        }
        String link = baseUrl + SIGN_IN_PATH;
        String intro = who + " has added you to their business in the CRM.";
        String step = "Sign in as usual and choose " + businessName + ".";
        return new InvitationEmail(
                "You've been added to " + businessName,
                greeting + "\n\n" + intro + "\n\n" + step + "\n" + link + "\n\n" + footer + "\n",
                html(greeting, intro, step, "Sign in", link, "", footer));
    }

    /** The HTML part (ButtonEmail): the link is a button and its address is not shown. */
    private static String html(
            String greeting, String intro, String step, String button, String link, String note, String footer) {
        return ButtonEmail.html(greeting, intro, step, button, link, note, footer);
    }
}
