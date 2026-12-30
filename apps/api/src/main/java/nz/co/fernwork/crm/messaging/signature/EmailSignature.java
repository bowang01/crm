package nz.co.fernwork.crm.messaging.signature;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import nz.co.fernwork.crm.shared.mail.EmailHtml;
import nz.co.fernwork.crm.shared.persistence.BaseEntity;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;

/**
 * A member's email signature in one business (docs/adr/0018). Only that member sees and changes it. Its HTML is
 * cleaned, and it shows only the member's own signature pictures.
 */
@Entity
@Table(name = "email_signatures")
class EmailSignature extends BaseEntity {

    static final int MAX_HTML = 20_000;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "body_html", nullable = false)
    private String bodyHtml;

    protected EmailSignature() {}

    static EmailSignature write(UUID userId, String html, Set<UUID> ownImages) {
        EmailSignature signature = new EmailSignature();
        signature.userId = userId;
        signature.change(html, ownImages);
        return signature;
    }

    /** VALIDATION_FAILED when nothing is left or it is too long; an empty signature is removed instead. */
    void change(String html, Set<UUID> ownImages) {
        String clean = EmailHtml.keepSignatureImages(EmailHtml.clean(html), ownImages);
        if (EmailHtml.isBlank(clean)) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "An empty signature is removed, not saved");
        }
        if (clean.length() > MAX_HTML) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "The signature is too long");
        }
        bodyHtml = clean;
    }

    void remove(Instant now) {
        markDeleted(now);
    }

    String getBodyHtml() {
        return bodyHtml;
    }
}
