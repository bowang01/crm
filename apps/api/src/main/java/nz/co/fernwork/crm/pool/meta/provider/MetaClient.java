package nz.co.fernwork.crm.pool.meta.provider;

import java.util.List;
import java.util.Optional;

/**
 * The only code that talks to Meta's Graph API (docs/adr/0013-lead-ad-intake.md). Plain HTTPS, no SDK. Every method
 * either works or throws {@link MetaException}; none logs a name, an address or a token.
 */
public interface MetaClient {

    /** False when connecting cannot work on this server (no app configured). */
    default boolean available() {
        return true;
    }

    /** True for the stand-in used on a development machine: it only pretends. */
    boolean local();

    /** The Facebook Login address the admin is sent to, to give consent. */
    String authorizationUrl(String redirectUri, String state);

    /** Swaps the code Facebook sent back for a long-lived user access token. */
    String exchangeCode(String code, String redirectUri);

    /** The Pages the admin manages, each with its page access token (which does not expire). */
    List<PageAccess> pages(String userToken);

    /** Subscribes the app to the Page's leadgen events, so its leads are delivered to the webhook. */
    void subscribe(String pageId, String pageToken);

    /** One lead, by the id the webhook sent. */
    MetaLead fetchLead(String leadgenId, String pageToken);

    record PageAccess(String pageId, String name, String pageToken) {}

    /**
     * A lead as Meta has it. platform is "fb" or "ig" when Meta says so.
     *
     * @param fields the answers, by the field name of the form (full_name, email, phone_number, or a question's own)
     */
    record MetaLead(String id, Optional<String> formId, Optional<String> platform, List<Field> fields) {}

    record Field(String name, List<String> values) {}
}
