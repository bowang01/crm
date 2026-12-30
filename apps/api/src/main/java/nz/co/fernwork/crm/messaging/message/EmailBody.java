package nz.co.fernwork.crm.messaging.message;

import java.util.Optional;
import nz.co.fernwork.crm.shared.mail.EmailHtml;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;

/**
 * The text of an email to send (docs/adr/0018): HTML from the editor, cleaned, with its plain text made from it;
 * or plain text alone. The plain text is what the activity, the thread and older mail programs show.
 */
record EmailBody(String text, Optional<String> html) {

    static final int MAX_TEXT = 10_000;

    /** VALIDATION_FAILED unless exactly one of them is given and something is left to send. */
    static EmailBody of(Optional<String> text, Optional<String> html) {
        if (text.isPresent() == html.isPresent()) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "Give exactly one of body and bodyHtml");
        }
        if (text.isPresent()) {
            String plain = text.get().strip();
            if (plain.isEmpty()) {
                throw new CrmException(ErrorCode.VALIDATION_FAILED, "An email needs a text");
            }
            return new EmailBody(plain, Optional.empty());
        }
        String clean = EmailHtml.clean(html.get());
        if (EmailHtml.isBlank(clean)) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "An email needs a text");
        }
        String plain = EmailHtml.toText(clean).strip();
        if (plain.length() > MAX_TEXT) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "The email is too long");
        }
        return new EmailBody(plain, Optional.of(clean));
    }
}
