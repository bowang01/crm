package nz.co.fernwork.crm.messaging.template;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Optional;
import nz.co.fernwork.crm.shared.persistence.BaseEntity;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;

/** An email or SMS text with words in braces that are filled in for a record (docs/domain-model.md). */
@Entity
@Table(name = "message_templates")
public class MessageTemplate extends BaseEntity {

    static final int MAX_EMAIL_BODY = 5000;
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

    protected MessageTemplate() {}

    static MessageTemplate create(MessageChannel channel, String name, Optional<String> subject, String body) {
        MessageTemplate template = new MessageTemplate();
        template.channel = channel;
        template.change(name, subject, body);
        return template;
    }

    /** The channel cannot change: an email template would lose its subject, an SMS template would gain one. */
    void change(String newName, Optional<String> newSubject, String newBody) {
        if (channel == MessageChannel.EMAIL
                && newSubject.filter(text -> !text.isBlank()).isEmpty()) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "An email template needs a subject");
        }
        if (channel == MessageChannel.SMS && newSubject.isPresent()) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "An SMS template has no subject");
        }
        if (newBody.length() > (channel == MessageChannel.EMAIL ? MAX_EMAIL_BODY : MAX_SMS_BODY)) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "The text is too long");
        }
        name = newName;
        subject = newSubject.orElse(null);
        body = newBody;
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
}
