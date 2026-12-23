package nz.co.fernwork.crm.pool.meta;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Optional;
import nz.co.fernwork.crm.pool.meta.MetaPageLookup.PageRow;
import nz.co.fernwork.crm.pool.meta.provider.MetaWebhookSecrets;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Meta's webhook for lead ads (docs/adr/0013-lead-ad-intake.md). The address check (GET) answers the challenge when
 * the verify token matches; a delivery (POST) must carry a valid signature of the app secret. A delivery only says
 * which lead is new on which Page; for each business that takes the Page's leads a job fetches the lead. Nothing is
 * stored here, and the answer is quick, as Meta wants.
 */
@Service
public class MetaWebhookService {

    private static final Logger LOG = LoggerFactory.getLogger(MetaWebhookService.class);

    /** More leadgen changes in one delivery than this are ignored. */
    static final int MAX_CHANGES = 1000;

    private final MetaWebhookSecrets secrets;
    private final MetaPageLookup metaPageLookup;
    private final FetchMetaLeadJob fetchMetaLeadJob;
    private final JsonMapper jsonMapper;

    MetaWebhookService(
            MetaWebhookSecrets secrets,
            MetaPageLookup metaPageLookup,
            FetchMetaLeadJob fetchMetaLeadJob,
            JsonMapper jsonMapper) {
        this.secrets = secrets;
        this.metaPageLookup = metaPageLookup;
        this.fetchMetaLeadJob = fetchMetaLeadJob;
        this.jsonMapper = jsonMapper;
    }

    /** The challenge to send back, or FORBIDDEN when the request is not Meta's check of this address. */
    public String verify(Optional<String> mode, Optional<String> verifyToken, Optional<String> challenge) {
        boolean ok = secrets.verifyToken().isPresent()
                && mode.filter("subscribe"::equals).isPresent()
                && verifyToken.isPresent()
                && challenge
                        .filter(text -> !text.isBlank() && text.length() <= 200)
                        .isPresent()
                && MessageDigest.isEqual(
                        secrets.verifyToken().get().getBytes(StandardCharsets.UTF_8),
                        verifyToken.get().getBytes(StandardCharsets.UTF_8));
        if (!ok) {
            throw new CrmException(ErrorCode.FORBIDDEN);
        }
        return challenge.get();
    }

    /** A delivery: FORBIDDEN without a valid signature; otherwise one job per lead and business. */
    public void receive(byte[] body, Optional<String> signature) {
        if (secrets.appSecret().isEmpty()
                || !MetaSignature.valid(secrets.appSecret().get(), body, signature)) {
            throw new CrmException(ErrorCode.FORBIDDEN);
        }
        JsonNode root;
        try {
            root = jsonMapper.readTree(body);
        } catch (JacksonException e) {
            // Signed, so it is Meta's; an error answer would only make Meta send it again and again
            LOG.warn("Meta delivery is not JSON; ignored");
            return;
        }
        if (!"page".equals(root.path("object").asString(""))) {
            return;
        }
        int seen = 0;
        for (JsonNode entry : root.path("entry")) {
            for (JsonNode change : entry.path("changes")) {
                if (!"leadgen".equals(change.path("field").asString(""))) {
                    continue;
                }
                if (++seen > MAX_CHANGES) {
                    LOG.warn("Meta delivery has more than {} leads; the rest are ignored", MAX_CHANGES);
                    return;
                }
                JsonNode value = change.path("value");
                Optional<String> leadgenId = id(value.path("leadgen_id"));
                Optional<String> pageId = id(value.path("page_id")).or(() -> id(entry.path("id")));
                if (leadgenId.isEmpty() || pageId.isEmpty()) {
                    continue;
                }
                for (PageRow row : metaPageLookup.findTakingLeads(pageId.get())) {
                    fetchMetaLeadJob.enqueue(row.tenantId(), row.pageRowId(), leadgenId.get());
                }
            }
        }
    }

    /** Meta sends ids as numbers or strings; only digits are accepted. */
    private static Optional<String> id(JsonNode node) {
        if (node == null || !node.isValueNode() || node.isNull()) {
            return Optional.empty();
        }
        String text = node.asString("").strip();
        return text.matches("\\d{1,40}") ? Optional.of(text) : Optional.empty();
    }
}
