package nz.co.fernwork.crm.invoicing.connection;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import nz.co.fernwork.crm.invoicing.connection.dto.UpdateXeroSettingsRequest;
import nz.co.fernwork.crm.invoicing.connection.dto.XeroConnectionResponse;
import nz.co.fernwork.crm.invoicing.provider.XeroClient;
import nz.co.fernwork.crm.invoicing.provider.XeroClient.Organisation;
import nz.co.fernwork.crm.invoicing.provider.XeroClient.XeroTokens;
import nz.co.fernwork.crm.invoicing.provider.XeroException;
import nz.co.fernwork.crm.shared.audit.AuditLogService;
import nz.co.fernwork.crm.shared.crypto.Pkce;
import nz.co.fernwork.crm.shared.crypto.TokenCipher;
import nz.co.fernwork.crm.shared.security.CurrentMember;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The Xero connection of the business (docs/adr/0009). Connecting, changing and disconnecting need the role
 * switch for business settings; anybody in the business can see whether it is connected. The invoicing jobs
 * get a working access token from {@link #accessFor}, which uses the refresh token under a row lock because
 * Xero replaces it on every use.
 */
@Service
public class XeroConnectionService {

    /** An access token is renewed when it has less than this left. */
    static final long TOKEN_MARGIN_SECONDS = 120;

    private static final String CALLBACK_PATH = "/api/v1/integrations/xero/callback";

    private final XeroConnectionRepository connectionRepository;
    private final XeroClient xeroClient;
    private final TokenCipher tokenCipher;
    private final AuditLogService auditLogService;
    private final CurrentUser currentUser;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;
    private final String publicBaseUrl;

    XeroConnectionService(
            XeroConnectionRepository connectionRepository,
            XeroClient xeroClient,
            TokenCipher tokenCipher,
            AuditLogService auditLogService,
            CurrentUser currentUser,
            PlatformTransactionManager transactionManager,
            Clock clock,
            @Value("${crm.public-base-url:}") String publicBaseUrl) {
        this.connectionRepository = connectionRepository;
        this.xeroClient = xeroClient;
        this.tokenCipher = tokenCipher;
        this.auditLogService = auditLogService;
        this.currentUser = currentUser;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.clock = clock;
        this.publicBaseUrl = publicBaseUrl.strip().replaceAll("/+$", "");
    }

    @Transactional(readOnly = true)
    public XeroConnectionResponse status() {
        currentUser.requireMember();
        return response(connectionRepository.findCurrent());
    }

    /** Whether the business has a Xero connection that works: invoices can be made. */
    @Transactional(readOnly = true)
    public boolean ready() {
        return connectionRepository
                .findCurrent()
                .filter(connection -> connection.getStatus() == XeroConnectionStatus.ACTIVE)
                .isPresent();
    }

    /**
     * Whether new invoices are made in Xero, also while the connection has to be made again. If not, because there is
     * no connection or an admin chose so, the CRM makes them (docs/adr/0014).
     */
    @Transactional(readOnly = true)
    public boolean newInvoicesInXero() {
        return connectionRepository
                .findCurrent()
                .filter(XeroConnection::isNewInvoicesInXero)
                .isPresent();
    }

    /** What the invoice form needs to know of a working connection. */
    public record FormSettings(
            String xeroTenantId,
            Instant connectedAt,
            String salesAccountCode,
            List<InvoiceFormField> hiddenInvoiceFields) {}

    /** Empty when the business has no connection that works. */
    @Transactional(readOnly = true)
    public Optional<FormSettings> formSettings() {
        return connectionRepository
                .findCurrent()
                .filter(connection -> connection.getStatus() == XeroConnectionStatus.ACTIVE)
                .map(connection -> new FormSettings(
                        connection.getXeroTenantId(),
                        connection.getConnectedAt(),
                        connection.getSalesAccountCode(),
                        connection.getHiddenInvoiceFields()));
    }

    /** Who and which business a connection is started for; checked again when Xero sends the admin back. */
    private String binding() {
        CurrentMember member = currentUser.requireMember();
        return member.tenantId() + ":" + member.userId();
    }

    /** The first step of connecting: where to send the admin, and the state to keep in their session. */
    public record Started(String authorizationUrl, String state, String binding) {}

    public Started begin() {
        currentUser.requireSettingsManager();
        requireAvailable();
        String state = Pkce.randomToken();
        return new Started(xeroClient.authorizationUrl(redirectUri(), state), state, binding());
    }

    /**
     * The second step: Xero sent the admin back with a code. The tokens are fetched first, so no database
     * connection waits for Xero, and then stored, encrypted, in one transaction.
     */
    public void complete(String code, String binding) {
        CurrentMember member = currentUser.requireSettingsManager();
        requireAvailable();
        if (!binding().equals(binding)) {
            // The admin switched to another business while at Xero: the organisation is not theirs to give to this one
            throw new CrmException(ErrorCode.CONFLICT, "The connection was started in another business");
        }
        XeroTokens tokens = xeroClient.exchangeCode(code, redirectUri());
        Organisation organisation =
                tokens.organisation().orElseThrow(() -> new XeroException(XeroException.REJECTED, false));
        Instant now = clock.instant();
        String refreshEncrypted = tokenCipher.encrypt(tokens.refreshToken());
        String accessEncrypted = tokenCipher.encrypt(tokens.accessToken());
        Instant expiresAt = now.plusSeconds(tokens.expiresInSeconds());
        transactionTemplate.executeWithoutResult(status -> {
            XeroConnection connection = connectionRepository
                    .findAndLockCurrent()
                    .map(existing -> {
                        existing.reconnect(
                                organisation.xeroTenantId(),
                                Optional.of(organisation.name()),
                                refreshEncrypted,
                                accessEncrypted,
                                expiresAt,
                                now);
                        return existing;
                    })
                    .orElseGet(() -> connectionRepository.save(XeroConnection.connect(
                            organisation.xeroTenantId(),
                            Optional.of(organisation.name()),
                            refreshEncrypted,
                            accessEncrypted,
                            expiresAt,
                            member.userId(),
                            now)));
            connectionRepository.flush();
            auditLogService.recordConnection(member.userId(), true, "xero_connections", connection.getId());
        });
    }

    /** Changes the default sales account, which fields the invoice form hides and where new invoices are made. */
    @Transactional
    public XeroConnectionResponse updateSettings(UpdateXeroSettingsRequest request) {
        currentUser.requireSettingsManager();
        XeroConnection connection =
                connectionRepository.findAndLockCurrent().orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        connection.checkVersion(request.version());
        connection.changeSalesAccountCode(request.salesAccountCode().strip());
        connection.hideInvoiceFields(request.hiddenInvoiceFields());
        connection.makeNewInvoicesInXero(request.newInvoicesInXero());
        connectionRepository.flush();
        return response(Optional.of(connection));
    }

    /** Removes the stored tokens; invoices already in Xero stay there. */
    @Transactional
    public void disconnect() {
        CurrentMember member = currentUser.requireSettingsManager();
        connectionRepository.findAndLockCurrent().ifPresent(connection -> {
            connection.disconnect(clock.instant());
            connectionRepository.flush();
            auditLogService.recordConnection(member.userId(), false, "xero_connections", connection.getId());
        });
    }

    /** What the invoicing jobs get. */
    public record Access(Kind kind, String token, String xeroTenantId, String salesAccountCode) {
        public enum Kind {
            READY,
            NOT_CONNECTED,
            NEEDS_RECONNECT
        }

        static Access of(Kind kind) {
            return new Access(kind, "", "", "");
        }
    }

    /**
     * A working access token for the business, refreshed when needed. The connection row is locked, the new
     * refresh token is saved with the new access token in the same transaction, and nothing else uses the
     * old one meanwhile. A refresh Xero refuses, or tokens that cannot be decrypted (the key changed), mark the
     * connection NEEDS_RECONNECT. Trouble that may pass is thrown as a retryable XeroException. Runs inside the
     * tenant (the invoicing jobs).
     */
    @Transactional
    public Access accessFor() {
        Optional<XeroConnection> found = connectionRepository.findAndLockCurrent();
        if (found.isEmpty()) {
            return Access.of(Access.Kind.NOT_CONNECTED);
        }
        XeroConnection connection = found.get();
        if (connection.getStatus() != XeroConnectionStatus.ACTIVE) {
            return Access.of(Access.Kind.NEEDS_RECONNECT);
        }
        Instant now = clock.instant();
        Optional<String> cached = connection.usableAccessToken(now, TOKEN_MARGIN_SECONDS);
        try {
            if (cached.isPresent()) {
                return ready(connection, tokenCipher.decrypt(cached.get()));
            }
        } catch (IllegalArgumentException unreadable) {
            // Not made with the current key
            return needsReconnect(connection);
        }
        String refreshToken;
        try {
            refreshToken =
                    tokenCipher.decrypt(connection.getRefreshTokenEncrypted().orElseThrow());
        } catch (IllegalArgumentException unreadable) {
            return needsReconnect(connection);
        }
        try {
            XeroTokens tokens = xeroClient.refresh(refreshToken);
            connection.storeTokens(
                    tokenCipher.encrypt(tokens.refreshToken()),
                    tokenCipher.encrypt(tokens.accessToken()),
                    now.plusSeconds(tokens.expiresInSeconds()));
            connectionRepository.flush();
            return ready(connection, tokens.accessToken());
        } catch (XeroException e) {
            if (e.authFailed()) {
                return needsReconnect(connection);
            }
            throw e;
        }
    }

    /** Xero refused an access token that looked good: forget it, the next use refreshes. */
    @Transactional
    public void dropAccessToken() {
        connectionRepository.findAndLockCurrent().ifPresent(connection -> {
            connection.forgetAccessToken();
            connectionRepository.flush();
        });
    }

    /** The same, unless somebody has renewed the token meanwhile: theirs is kept. */
    @Transactional
    public void dropAccessToken(String refused) {
        connectionRepository
                .findAndLockCurrent()
                .filter(connection -> connection
                        .usableAccessToken(clock.instant(), 0)
                        .filter(stored -> refused.equals(tokenCipher.decrypt(stored)))
                        .isPresent())
                .ifPresent(connection -> {
                    connection.forgetAccessToken();
                    connectionRepository.flush();
                });
    }

    private static Access ready(XeroConnection connection, String token) {
        return new Access(Access.Kind.READY, token, connection.getXeroTenantId(), connection.getSalesAccountCode());
    }

    private Access needsReconnect(XeroConnection connection) {
        connection.markNeedsReconnect();
        connectionRepository.flush();
        return Access.of(Access.Kind.NEEDS_RECONNECT);
    }

    private XeroConnectionResponse response(Optional<XeroConnection> connection) {
        return new XeroConnectionResponse(
                available(),
                xeroClient.local(),
                connection.isPresent(),
                connection.map(XeroConnection::getStatus),
                connection.flatMap(XeroConnection::getOrganisationName),
                connection.map(XeroConnection::getSalesAccountCode),
                connection.map(XeroConnection::getHiddenInvoiceFields).orElse(List.of()),
                connection.filter(XeroConnection::isNewInvoicesInXero).isPresent(),
                connection.map(XeroConnection::getVersion).orElse(0));
    }

    private boolean available() {
        return tokenCipher.available() && xeroClient.available() && (xeroClient.local() || !publicBaseUrl.isBlank());
    }

    private void requireAvailable() {
        if (!available()) {
            throw new CrmException(ErrorCode.INTEGRATION_NOT_CONFIGURED);
        }
    }

    private String redirectUri() {
        return publicBaseUrl + CALLBACK_PATH;
    }
}
