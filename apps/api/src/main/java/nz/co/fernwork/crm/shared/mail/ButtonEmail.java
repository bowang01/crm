package nz.co.fernwork.crm.shared.mail;

import org.springframework.web.util.HtmlUtils;

/**
 * The HTML part of the CRM's own account emails (invitation, password reset): short paragraphs and one button whose
 * address is not shown. Inline styles and a table, because many mail apps drop style sheets. Every text is escaped,
 * since names come from people.
 */
public final class ButtonEmail {

    private ButtonEmail() {}

    /** @param note shown below the button; empty for none */
    public static String html(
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
