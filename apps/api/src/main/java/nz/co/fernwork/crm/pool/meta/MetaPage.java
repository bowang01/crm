package nz.co.fernwork.crm.pool.meta;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.persistence.BaseEntity;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;

/**
 * A Facebook Page a business connected (docs/adr/0013-lead-ad-intake.md). Its lead ads on Facebook go to the pool of
 * its Facebook source, those on Instagram to the pool of its Instagram source; leads of a platform without a source
 * are not taken in. The page access token is stored encrypted.
 */
@Entity
@Table(name = "meta_pages")
class MetaPage extends BaseEntity {

    @Column(name = "page_id", nullable = false, length = 40, updatable = false)
    private String pageId;

    @Column(name = "page_name", nullable = false, length = 200)
    private String pageName;

    @Column(name = "page_token_encrypted")
    private String pageTokenEncrypted;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private MetaPageStatus status;

    /** The source of the Facebook leads. */
    @Column(name = "source_id")
    private UUID sourceId;

    @Column(name = "instagram_source_id")
    private UUID instagramSourceId;

    @Column(name = "subscribed", nullable = false)
    private boolean subscribed;

    @Column(name = "connected_at", nullable = false)
    private Instant connectedAt;

    @Column(name = "connected_by_id", nullable = false)
    private UUID connectedById;

    protected MetaPage() {}

    static MetaPage connect(String pageId, String pageName, String tokenEncrypted, UUID connectedById, Instant now) {
        MetaPage page = new MetaPage();
        page.pageId = pageId;
        page.reconnect(pageName, tokenEncrypted, connectedById, now);
        return page;
    }

    /** Consent given again: a new token, working again. The source stays. */
    void reconnect(String pageName, String tokenEncrypted, UUID connectedById, Instant now) {
        this.pageName = cut(pageName);
        this.pageTokenEncrypted = tokenEncrypted;
        this.status = MetaPageStatus.ACTIVE;
        this.connectedById = connectedById;
        this.connectedAt = now;
    }

    /**
     * The sources whose pools get the Page's Facebook and Instagram leads, or none. A source needs the app subscribed
     * to the Page first (subscribed), which only a working token can do.
     */
    void link(Optional<UUID> facebookSourceId, Optional<UUID> newInstagramSourceId) {
        if ((facebookSourceId.isPresent() || newInstagramSourceId.isPresent()) && status != MetaPageStatus.ACTIVE) {
            throw new CrmException(ErrorCode.CONFLICT, "Connect Facebook again first");
        }
        sourceId = facebookSourceId.orElse(null);
        instagramSourceId = newInstagramSourceId.orElse(null);
    }

    void markSubscribed() {
        subscribed = true;
    }

    /** The subscription on Meta's side may still stand; connecting again subscribes the Page once more anyway. */
    void markNeedsReconnect() {
        status = MetaPageStatus.NEEDS_RECONNECT;
    }

    /** The token is cleared; leads delivered later for the Page are ignored. */
    void disconnect(Instant now) {
        pageTokenEncrypted = null;
        sourceId = null;
        instagramSourceId = null;
        subscribed = false;
        markDeleted(now);
    }

    /** Whether leads of the Page are taken in: a working token and a source for at least one platform. */
    boolean takesLeads() {
        return status == MetaPageStatus.ACTIVE && (sourceId != null || instagramSourceId != null);
    }

    /** The source for a lead from Instagram or from Facebook; empty when that platform's leads are not taken in. */
    Optional<UUID> sourceFor(boolean instagram) {
        return Optional.ofNullable(instagram ? instagramSourceId : sourceId);
    }

    private static String cut(String name) {
        String stripped = name.strip();
        return stripped.length() <= 200 ? stripped : stripped.substring(0, 200);
    }

    String getPageId() {
        return pageId;
    }

    String getPageName() {
        return pageName;
    }

    MetaPageStatus getStatus() {
        return status;
    }

    Optional<UUID> getSourceId() {
        return Optional.ofNullable(sourceId);
    }

    Optional<UUID> getInstagramSourceId() {
        return Optional.ofNullable(instagramSourceId);
    }

    boolean isSubscribed() {
        return subscribed;
    }

    Optional<String> getPageTokenEncrypted() {
        return Optional.ofNullable(pageTokenEncrypted);
    }
}
