package nz.co.fernwork.crm.pool.meta;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import nz.co.fernwork.crm.pool.PoolIntakeService;
import nz.co.fernwork.crm.pool.meta.dto.LinkMetaPageRequest;
import nz.co.fernwork.crm.pool.meta.dto.MetaConnectionResponse;
import nz.co.fernwork.crm.pool.meta.dto.MetaPageResponse;
import nz.co.fernwork.crm.pool.meta.provider.MetaClient;
import nz.co.fernwork.crm.pool.meta.provider.MetaClient.PageAccess;
import nz.co.fernwork.crm.pool.meta.provider.MetaException;
import nz.co.fernwork.crm.settings.spi.SettingsLinkService;
import nz.co.fernwork.crm.shared.audit.AuditLogService;
import nz.co.fernwork.crm.shared.crypto.Pkce;
import nz.co.fernwork.crm.shared.crypto.TokenCipher;
import nz.co.fernwork.crm.shared.security.CurrentMember;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import nz.co.fernwork.crm.shared.security.Permission;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The Facebook Pages of the business (docs/adr/0013-lead-ad-intake.md). Connecting, choosing sources and
 * disconnecting need the role switch for business settings. Connecting stores every Page the admin manages; a Page
 * takes leads in once it has a platform source, which subscribes the app to its leadgen events. Meta is never
 * called while a database transaction is open.
 */
@Service
public class MetaPageService {

    private static final Logger LOG = LoggerFactory.getLogger(MetaPageService.class);

    /** The app's page Facebook sends the admin back to; it posts the code to the API (MetaPageController). */
    private static final String CALLBACK_PATH = "/settings/meta/callback";

    private static final String WEBHOOK_PATH = "/api/v1/public/meta/webhook";

    private final MetaPageRepository metaPageRepository;
    private final MetaClient metaClient;
    private final TokenCipher tokenCipher;
    private final SettingsLinkService settingsLinkService;
    private final AuditLogService auditLogService;
    private final CurrentUser currentUser;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;
    private final String publicBaseUrl;

    MetaPageService(
            MetaPageRepository metaPageRepository,
            MetaClient metaClient,
            TokenCipher tokenCipher,
            SettingsLinkService settingsLinkService,
            AuditLogService auditLogService,
            CurrentUser currentUser,
            PlatformTransactionManager transactionManager,
            Clock clock,
            @Value("${crm.public-base-url:}") String publicBaseUrl) {
        this.metaPageRepository = metaPageRepository;
        this.metaClient = metaClient;
        this.tokenCipher = tokenCipher;
        this.settingsLinkService = settingsLinkService;
        this.auditLogService = auditLogService;
        this.currentUser = currentUser;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.clock = clock;
        this.publicBaseUrl = publicBaseUrl.strip().replaceAll("/+$", "");
    }

    @Transactional(readOnly = true)
    public MetaConnectionResponse status() {
        currentUser.require(Permission.MANAGE_SETTINGS);
        return response();
    }

    /** Who and which business a connection is started for; checked again when Facebook sends the admin back. */
    private String binding() {
        CurrentMember member = currentUser.requireMember();
        return member.tenantId() + ":" + member.userId();
    }

    /** The first step of connecting: where to send the admin, and the state to keep in their session. */
    public record Started(String authorizationUrl, String state, String binding) {}

    public Started begin() {
        currentUser.require(Permission.MANAGE_SETTINGS);
        requireAvailable();
        String state = Pkce.randomToken();
        return new Started(metaClient.authorizationUrl(redirectUri(), state), state, binding());
    }

    /**
     * The second step: Facebook sent the admin back with a code. The token and the Pages are fetched first, then
     * every Page is stored or renewed, encrypted, in one transaction. Pages that already take leads are subscribed
     * again afterwards, because the admin may have removed the app on Facebook.
     */
    public void complete(String code, String binding) {
        CurrentMember member = currentUser.require(Permission.MANAGE_SETTINGS);
        requireAvailable();
        if (!binding().equals(binding)) {
            // The admin switched to another business while at Facebook: the Pages are not theirs to give to this one
            throw new CrmException(ErrorCode.CONFLICT, "The connection was started in another business");
        }
        String userToken = metaClient.exchangeCode(code, redirectUri());
        List<PageAccess> pages = metaClient.pages(userToken);
        Instant now = clock.instant();
        List<PageAccess> encrypted = pages.stream()
                .map(page -> new PageAccess(page.pageId(), page.name(), tokenCipher.encrypt(page.pageToken())))
                .toList();
        List<UUID> toSubscribe = transactionTemplate.execute(status -> {
            Map<String, MetaPage> existing = metaPageRepository.findAndLockCurrent().stream()
                    .collect(Collectors.toMap(MetaPage::getPageId, Function.identity()));
            List<UUID> linked = new ArrayList<>();
            for (PageAccess page : encrypted) {
                MetaPage row = existing.get(page.pageId());
                if (row == null) {
                    row = metaPageRepository.save(
                            MetaPage.connect(page.pageId(), page.name(), page.pageToken(), member.userId(), now));
                } else {
                    row.reconnect(page.name(), page.pageToken(), member.userId(), now);
                }
                metaPageRepository.flush();
                auditLogService.recordConnection(member.userId(), true, "meta_pages", row.getId());
                if (row.takesLeads()) {
                    linked.add(row.getId());
                }
            }
            return linked;
        });
        Map<String, String> plainTokens =
                pages.stream().collect(Collectors.toMap(PageAccess::pageId, PageAccess::pageToken, (a, b) -> a));
        for (UUID id : toSubscribe == null ? List.<UUID>of() : toSubscribe) {
            subscribeQuietly(id, plainTokens);
        }
    }

    private void subscribeQuietly(UUID id, Map<String, String> plainTokens) {
        Optional<String> pageId = transactionTemplate.execute(
                status -> metaPageRepository.findLiveById(id).map(MetaPage::getPageId));
        if (pageId == null || pageId.isEmpty() || !plainTokens.containsKey(pageId.get())) {
            return;
        }
        try {
            metaClient.subscribe(pageId.get(), plainTokens.get(pageId.get()));
            transactionTemplate.executeWithoutResult(
                    status -> metaPageRepository.findAndLockById(id).ifPresent(page -> {
                        page.markSubscribed();
                        metaPageRepository.flush();
                    }));
        } catch (MetaException e) {
            LOG.warn("Subscribing Meta page row {} failed (code {})", id, e.code());
        }
    }

    /** What linking needs from the Page before Meta is called. */
    private record Prepared(String pageId, Optional<String> token, boolean broken) {}

    /**
     * Chooses the platform sources whose pools get the Page's Facebook and Instagram leads, or none. Choosing a
     * source subscribes the app to the Page first, when it was not yet; a token Meta refuses marks the Page
     * NEEDS_RECONNECT.
     */
    public MetaConnectionResponse link(UUID id, LinkMetaPageRequest request) {
        currentUser.require(Permission.MANAGE_SETTINGS);
        Optional<UUID> facebookSourceId = orEmpty(request.sourceId());
        Optional<UUID> instagramSourceId = orEmpty(request.instagramSourceId());
        boolean anySource = facebookSourceId.isPresent() || instagramSourceId.isPresent();
        Prepared prepared = transactionTemplate.execute(status -> {
            MetaPage page =
                    metaPageRepository.findAndLockById(id).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
            page.checkVersion(request.version());
            // Checked before Meta is called, so a wrong source never subscribes the app
            facebookSourceId.ifPresent(this::requireLeadAdSource);
            instagramSourceId.ifPresent(this::requireLeadAdSource);
            if (!anySource || page.isSubscribed() || page.getStatus() != MetaPageStatus.ACTIVE) {
                return new Prepared(page.getPageId(), Optional.empty(), false);
            }
            try {
                return new Prepared(
                        page.getPageId(),
                        Optional.of(
                                tokenCipher.decrypt(page.getPageTokenEncrypted().orElseThrow())),
                        false);
            } catch (IllegalArgumentException unreadable) {
                // Not made with the current key
                page.markNeedsReconnect();
                metaPageRepository.flush();
                return new Prepared(page.getPageId(), Optional.empty(), true);
            }
        });
        if (prepared.broken()) {
            throw new CrmException(ErrorCode.CONFLICT, "Connect Facebook again first");
        }
        boolean subscribedNow = false;
        if (prepared.token().isPresent()) {
            requireAvailable();
            try {
                metaClient.subscribe(prepared.pageId(), prepared.token().get());
                subscribedNow = true;
            } catch (MetaException e) {
                if (e.authFailed()) {
                    markNeedsReconnect(id);
                }
                LOG.warn("Subscribing Meta page row {} failed (code {})", id, e.code());
                throw new CrmException(ErrorCode.CONFLICT, "Facebook did not accept the Page; connect Facebook again");
            }
        }
        boolean subscribed = subscribedNow;
        transactionTemplate.executeWithoutResult(status -> {
            MetaPage page =
                    metaPageRepository.findAndLockById(id).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
            page.checkVersion(request.version());
            facebookSourceId.ifPresent(this::requireLeadAdSource);
            instagramSourceId.ifPresent(this::requireLeadAdSource);
            page.link(facebookSourceId, instagramSourceId);
            if (subscribed) {
                page.markSubscribed();
            }
            metaPageRepository.flush();
        });
        return transactionTemplate.execute(status -> response());
    }

    /** Removes every Page and its token; leads delivered for them later are ignored. */
    @Transactional
    public void disconnect() {
        CurrentMember member = currentUser.require(Permission.MANAGE_SETTINGS);
        Instant now = clock.instant();
        for (MetaPage page : metaPageRepository.findAndLockCurrent()) {
            page.disconnect(now);
            metaPageRepository.flush();
            auditLogService.recordConnection(member.userId(), false, "meta_pages", page.getId());
        }
    }

    /** What the lead job needs: the Page's sources for Facebook and Instagram leads, and its token. */
    public record LeadAccess(Optional<UUID> facebookSourceId, Optional<UUID> instagramSourceId, String pageToken) {

        /** The source for a lead from Instagram or from Facebook; empty when that platform's leads are not taken in. */
        public Optional<UUID> sourceFor(boolean instagram) {
            return instagram ? instagramSourceId : facebookSourceId;
        }
    }

    /**
     * The sources and the token of a Page that takes leads, inside the tenant (the lead job). Empty when the Page is
     * gone, has no source, needs a new connection, or its token cannot be read (then it is marked NEEDS_RECONNECT).
     */
    @Transactional
    public Optional<LeadAccess> accessFor(UUID id) {
        Optional<MetaPage> found = metaPageRepository.findLiveById(id).filter(MetaPage::takesLeads);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        MetaPage page = found.get();
        try {
            return Optional.of(new LeadAccess(
                    page.getSourceId(),
                    page.getInstagramSourceId(),
                    tokenCipher.decrypt(page.getPageTokenEncrypted().orElseThrow())));
        } catch (IllegalArgumentException unreadable) {
            page.markNeedsReconnect();
            metaPageRepository.flush();
            return Optional.empty();
        }
    }

    /** Meta refused the Page's token: the business has to connect again. */
    @Transactional
    public void markNeedsReconnect(UUID id) {
        metaPageRepository.findAndLockById(id).ifPresent(page -> {
            page.markNeedsReconnect();
            metaPageRepository.flush();
        });
    }

    private MetaConnectionResponse response() {
        List<MetaPageResponse> pages = metaPageRepository.findCurrent().stream()
                .map(page -> new MetaPageResponse(
                        page.getId(),
                        page.getPageId(),
                        page.getPageName(),
                        page.getStatus(),
                        page.getSourceId(),
                        page.getInstagramSourceId(),
                        page.isSubscribed(),
                        page.getVersion()))
                .toList();
        return new MetaConnectionResponse(available(), metaClient.local(), publicBaseUrl + WEBHOOK_PATH, pages);
    }

    private boolean available() {
        return tokenCipher.available() && metaClient.available() && (metaClient.local() || !publicBaseUrl.isBlank());
    }

    private void requireAvailable() {
        if (!available()) {
            throw new CrmException(ErrorCode.INTEGRATION_NOT_CONFIGURED);
        }
    }

    /** A field left out of the JSON body arrives as null. */
    private static <T> Optional<T> orEmpty(Optional<T> value) {
        return value == null ? Optional.empty() : value;
    }

    private String redirectUri() {
        return publicBaseUrl + CALLBACK_PATH;
    }

    /** Locks the source for share; it must be a shown platform source. Runs inside a transaction. */
    private void requireLeadAdSource(UUID sourceId) {
        settingsLinkService
                .lockSource(sourceId)
                .filter(PoolIntakeService::takesLeadAds)
                .orElseThrow(() -> new CrmException(ErrorCode.VALIDATION_FAILED, "Choose a shown platform source"));
    }
}
