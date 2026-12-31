package nz.co.fernwork.crm.messaging.message;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Message-ID headers of the email the CRM sends (RFC 5322: an id in angle brackets with a domain part), and the
 * In-Reply-To and References headers that keep a reply in its thread in the customer's mail program.
 */
final class MessageIds {

    /** Only the newest ids go into References; mail programs cut long ones anyway. */
    static final int MAX_REFERENCES = 20;

    private static final String FALLBACK_DOMAIN = "crm.invalid";

    private MessageIds() {}

    /** The domain of the sending address, lowercase; a placeholder when none is configured. */
    static String domainOf(String fromAddress) {
        int at = fromAddress.lastIndexOf('@');
        String domain = at < 0 ? "" : fromAddress.substring(at + 1).strip().toLowerCase(Locale.ROOT);
        return domain.matches("[a-z0-9.-]+") ? domain : FALLBACK_DOMAIN;
    }

    static String newMessageId(String domain) {
        return "<" + UUID.randomUUID() + "@" + domain + ">";
    }

    /** The References header for a reply: the earlier ids of the thread, oldest first, the newest 20 at most. */
    static List<String> references(List<String> earlierIdsOldestFirst) {
        int from = Math.max(0, earlierIdsOldestFirst.size() - MAX_REFERENCES);
        return earlierIdsOldestFirst.subList(from, earlierIdsOldestFirst.size());
    }
}
