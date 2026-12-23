package nz.co.fernwork.crm.pool.meta.provider;

import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Used on a development machine when no Meta app is configured. Nothing leaves the machine: consent comes straight
 * back, the admin "manages" two invented Pages, and any lead id gives an invented lead. Logs hold only ids.
 */
public class LocalMetaClient implements MetaClient {

    private static final Logger LOG = LoggerFactory.getLogger(LocalMetaClient.class);

    /** The "code" the local consent step sends back. */
    public static final String LOCAL_CODE = "local";

    @Override
    public boolean local() {
        return true;
    }

    @Override
    public String authorizationUrl(String redirectUri, String state) {
        return redirectUri + "?code=" + LOCAL_CODE + "&state=" + state;
    }

    @Override
    public String exchangeCode(String code, String redirectUri) {
        if (!LOCAL_CODE.equals(code)) {
            throw new MetaException(MetaException.REJECTED);
        }
        return "local-user-token";
    }

    @Override
    public List<PageAccess> pages(String userToken) {
        return List.of(
                new PageAccess("100000000000001", "Local test page", "local-page-token-1"),
                new PageAccess("100000000000002", "Second local page", "local-page-token-2"));
    }

    @Override
    public void subscribe(String pageId, String pageToken) {
        LOG.info("Local Meta: Page {} subscribed to leadgen", pageId);
    }

    @Override
    public MetaLead fetchLead(String leadgenId, String pageToken) {
        String digits = leadgenId.replaceAll("\\D", "");
        String tail = digits.length() > 4 ? digits.substring(digits.length() - 4) : digits;
        return new MetaLead(
                leadgenId,
                Optional.of("200000000000001"),
                Optional.of(tail.isEmpty() || (tail.charAt(tail.length() - 1) - '0') % 2 == 0 ? "fb" : "ig"),
                List.of(
                        new Field("full_name", List.of("Test Lead " + tail)),
                        new Field("email", List.of("test.lead" + tail + "@example.com")),
                        new Field(
                                "phone_number",
                                List.of("+6421555" + String.format("%4s", tail).replace(' ', '0'))),
                        new Field("what_do_you_need_help_with?", List.of("A new fence"))));
    }
}
