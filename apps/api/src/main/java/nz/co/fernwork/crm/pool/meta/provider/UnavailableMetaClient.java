package nz.co.fernwork.crm.pool.meta.provider;

import java.util.List;

/** Used on a server without a Meta app: connecting is refused (docs/adr/0013-lead-ad-intake.md). */
public class UnavailableMetaClient implements MetaClient {

    @Override
    public boolean available() {
        return false;
    }

    @Override
    public boolean local() {
        return false;
    }

    @Override
    public String authorizationUrl(String redirectUri, String state) {
        throw new MetaException(MetaException.REJECTED);
    }

    @Override
    public String exchangeCode(String code, String redirectUri) {
        throw new MetaException(MetaException.REJECTED);
    }

    @Override
    public List<PageAccess> pages(String userToken) {
        throw new MetaException(MetaException.REJECTED);
    }

    @Override
    public void subscribe(String pageId, String pageToken) {
        throw new MetaException(MetaException.REJECTED);
    }

    @Override
    public MetaLead fetchLead(String leadgenId, String pageToken) {
        throw new MetaException(MetaException.REJECTED);
    }
}
