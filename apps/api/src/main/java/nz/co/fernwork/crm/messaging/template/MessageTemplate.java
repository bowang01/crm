package nz.co.fernwork.crm.messaging.template;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Optional;
import nz.co.fernwork.crm.shared.mail.EmailHtml;
import nz.co.fernwork.crm.shared.persistence.BaseEntity;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;

/** An email or SMS text with words in braces that are filled in for a record (docs/domain-model.md). */
@Entity
@Table(name = "message_templates")
public class MessageTemplate extends BaseEntity {

    /** The plain text of an email template (docs/adr/0018: was 5000). */
    static final int MAX_EMAIL_BODY = 10_000;

    static final int MAX_SMS_BODY = 1000;

    @Enumerated(EnumType.STRING)
    @Column(name = "channel", nullable = false, length = 30, updatable = false)
    private MessageChannel channel;

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @Column(name = "subject", length = 300)
    private String subject;

    @Column(name = "body", nullable = false)
    private String body;

    @Column(name = "body_html")
    private String bodyHtml;

    protected MessageTemplate() {}

    /** An email template is written as HTML (bodyHtml), an SMS template as plain text (body). */
    static MessageTemplate create(
            MessageChannel channel,
            String name,
            Optional<String> subject,
            Optional<String> body,
            Optional<String> bodyHtml) {
        MessageTemplate template = new MessageTemplate();
        template.channel = channel;
        template.change(name, subject, body, bodyHtml);
        return template;
    }

    /**
     * The channel cannot change: an email template would lose its subject, an SMS template would gain one. The
     * HTML of an email template is cleaned and its plain text derived from it (docs/adr/0018).
     */
    void change(String newName, Optional<String> newSubject, Optional<String> newBody, Optional<String> newHtml) {
        if (channel == MessageChannel.EMAIL) {
            if (newSubject.filter(text -> !text.isBlank()).isEmpty()) {
                throw new CrmException(ErrorCode.VALIDATION_FAILED, "An email template needs a subject");
            }
            String html = EmailHtml.clean(newHtml.orElse(""));
            if (EmailHtml.isBlank(html)) {
                throw new CrmException(ErrorCode.VALIDATION_FAILED, "An email template needs a text");
            }
            String text = EmailHtml.toText(html);
            if (html.length() > EmailHtml.MAX_HTML || text.length() > MAX_EMAIL_BODY) {
                throw new CrmException(ErrorCode.VALIDATION_FAILED, "The text is too long");
            }
            body = text;
            bodyHtml = html;
        } else {
            if (newSubject.isPresent() || newHtml.isPresent()) {
                throw new CrmException(ErrorCode.VALIDATION_FAILED, "An SMS template has no subject and no formatting");
            }
            String text = newBody.map(String::strip).orElse("");
            if (text.isEmpty()) {
                throw new CrmException(ErrorCode.VALIDATION_FAILED, "An SMS template needs a text");
            }
            if (text.length() > MAX_SMS_BODY) {
                throw new CrmException(ErrorCode.VALIDATION_FAILED, "The text is too long");
            }
            body = text;
            bodyHtml = null;
        }
        name = newName;
        subject = newSubject.orElse(null);
    }

    void delete(Instant now) {
        markDeleted(now);
    }

    MessageChannel getChannel() {
        return channel;
    }

    Optional<String> getSubject() {
        return Optional.ofNullable(subject);
    }

    String getBody() {
        return body;
    }

    Optional<String> getBodyHtml() {
        return Optional.ofNullable(bodyHtml);
    }
}
