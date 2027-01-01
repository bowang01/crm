package nz.co.fernwork.crm.tenancy.member;

import java.util.Optional;
import org.springframework.web.util.HtmlUtils;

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

    /**
     * The HTML part: the link is a button and its address is not shown. Inline styles and a table, because many mail
     * apps drop style sheets. Every text is escaped, since names come from people.
     */
    private static String html(
            String greeting, String intro, String step, String button, String link, String note, String footer) {
        String p = "<p style=\"margin:0 0 16px\">";
        return "<!DOCTYPE html><html><body style=\"margin:0;padding:24px;background:#f4f4f5\">"
                + "<div style=\"max-width:520px;margin:0 auto;padding:32px;background:#ffffff;border-radius:12px;"
                + "font:16px/1.5 Arial,Helvetica,sans-serif;color:#18181b\">"
                + p + esc(greeting) + "</p>"
                + p + esc(intro) + "</p>"
                + p + esc(step) + "</p>"
                + "<table role=\"presentation\" cellspacing=\"0\" cellpadding=\"0\" style=\"margin:8px 0 24px\"><tr>"
                + "<td style=\"border-radius:8px;background:#4f46e5\">"
                + "<a href=\"" + esc(link) + "\" style=\"display:inline-block;padding:12px 24px;color:#ffffff;"
                + "font-weight:bold;text-decoration:none;border-radius:8px\">" + esc(button) + "</a>"
                + "</td></tr></table>"
                + (note.isEmpty() ? "" : p + esc(note) + "</p>")
                + "<p style=\"margin:24px 0 0;font-size:13px;color:#71717a\">" + esc(footer) + "</p>"
                + "</div></body></html>";
    }

    private static String esc(String text) {
        return HtmlUtils.htmlEscape(text);
    }
}
