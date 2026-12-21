package nz.co.fernwork.crm.calendar.connection;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.activities.spi.MeetingCalendarService;
import nz.co.fernwork.crm.calendar.connection.dto.CalendarConnectionResponse;
import nz.co.fernwork.crm.calendar.provider.CalendarClient;
import nz.co.fernwork.crm.calendar.provider.CalendarClient.Tokens;
import nz.co.fernwork.crm.calendar.provider.CalendarException;
import nz.co.fernwork.crm.shared.audit.AuditLogService;
import nz.co.fernwork.crm.shared.crypto.Pkce;
import nz.co.fernwork.crm.shared.crypto.TokenCipher;
import nz.co.fernwork.crm.shared.security.CurrentMember;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Connects and disconnects the signed-in member's Outlook, and gives the sync job a working access token
 * (docs/adr/0009). Nobody can see or use another member's connection: every method works for the signed-in
 * member, except {@link #accessFor} and {@link #dropAccessToken}, which the sync job calls for the owner of a
 * meeting inside the tenant.
 */
@Service
public class CalendarConnectionService {

    /** An access token is renewed when it has less than this left. */
    static final long TOKEN_MARGIN_SECONDS = 120;

    private static final String CALLBACK_PATH = "/api/v1/integrations/microsoft/callback";

    private final CalendarConnectionRepository connectionRepository;
    private final CalendarClient calendarClient;
    private final TokenCipher tokenCipher;
    private final MeetingCalendarService meetingCalendarService;
    private final AuditLogService auditLogService;
    private final CurrentUser currentUser;
    private final JdbcClient jdbcClient;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;
    private final String publicBaseUrl;

    CalendarConnectionService(
            CalendarConnectionRepository connectionRepository,
            CalendarClient calendarClient,
            TokenCipher tokenCipher,
            MeetingCalendarService meetingCalendarService,
            AuditLogService auditLogService,
            CurrentUser currentUser,
            JdbcClient jdbcClient,
            PlatformTransactionManager transactionManager,
            Clock clock,
            @Value("${crm.public-base-url:}") String publicBaseUrl) {
        this.connectionRepository = connectionRepository;
        this.calendarClient = calendarClient;
        this.tokenCipher = tokenCipher;
        this.meetingCalendarService = meetingCalendarService;
        this.auditLogService = auditLogService;
        this.currentUser = currentUser;
        this.jdbcClient = jdbcClient;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.clock = clock;
        this.publicBaseUrl = publicBaseUrl.strip().replaceAll("/+$", "");
    }

    /** What the member sees on the settings page. */
    @Transactional(readOnly = true)
    public CalendarConnectionResponse status() {
        CurrentMember member = currentUser.requireMember();
        Optional<CalendarConnection> connection =
                connectionRepository.findByUser(member.userId(), CalendarProvider.MICROSOFT);
        return new CalendarConnectionResponse(
                available(),
                calendarClient.local(),
                connection.isPresent(),
                connection.map(CalendarConnection::getStatus),
                connection.flatMap(CalendarConnection::getAccountEmail));
    }

    /** The first step of connecting: where to send the member, and the secrets to keep in their session. */
    public record Started(String authorizationUrl, String state, String codeVerifier) {}

    public Started begin() {
        currentUser.requireMember();
        requireAvailable();
        String state = Pkce.randomToken();
        String verifier = Pkce.randomToken();
        return new Started(
                calendarClient.authorizationUrl(redirectUri(), state, Pkce.challenge(verifier)), state, verifier);
    }

    /**
     * The second step: the service sent the member back with a code. The tokens are fetched first, so no database
     * connection waits for the service, and then stored, encrypted, in one transaction.
     */
    public void complete(String code, String codeVerifier) {
        CurrentMember member = currentUser.requireMember();
        requireAvailable();
        Tokens tokens = calendarClient.exchangeCode(code, redirectUri(), codeVerifier);
        String refreshToken =
                tokens.refreshToken().orElseThrow(() -> new CalendarException(CalendarException.AUTH, false));
        Instant now = clock.instant();
        String refreshEncrypted = tokenCipher.encrypt(refreshToken);
        String accessEncrypted = tokenCipher.encrypt(tokens.accessToken());
        Instant expiresAt = now.plusSeconds(tokens.expiresInSeconds());
        transactionTemplate.executeWithoutResult(status -> {
            CalendarConnection connection = connectionRepository
                    .findAndLockByUser(member.userId(), CalendarProvider.MICROSOFT)
                    .map(existing -> {
                        existing.reconnect(tokens.accountEmail(), refreshEncrypted, accessEncrypted, expiresAt, now);
                        return existing;
                    })
                    .orElseGet(() -> connectionRepository.save(CalendarConnection.connect(
                            member.userId(),
                            CalendarProvider.MICROSOFT,
                            tokens.accountEmail(),
                            refreshEncrypted,
                            accessEncrypted,
                            expiresAt,
                            now)));
            connectionRepository.flush();
            auditLogService.recordConnection(member.userId(), true, "calendar_connections", connection.getId());
            meetingCalendarService.requestSyncOfUpcoming(member.userId());
        });
    }

    /** Removes the stored tokens; events already in Outlook stay. */
    @Transactional
    public void disconnect() {
        CurrentMember member = currentUser.requireMember();
        connectionRepository
                .findAndLockByUser(member.userId(), CalendarProvider.MICROSOFT)
                .ifPresent(connection -> {
                    connection.disconnect(clock.instant());
                    connectionRepository.flush();
                    auditLogService.recordConnection(
                            member.userId(), false, "calendar_connections", connection.getId());
                    meetingCalendarService.detachUser(member.userId());
                });
    }

    /** What the sync job gets for the owner of a meeting. */
    public record Access(Kind kind, String token) {
        public enum Kind {
            READY,
            NOT_CONNECTED,
            NEEDS_RECONNECT
        }

        static Access of(Kind kind) {
            return new Access(kind, "");
        }
    }

    /**
     * A working access token for the member, refreshed when needed, with the row locked so the refresh token is
     * used once at a time. Runs inside the tenant (the sync job). A member who is no longer active has no
     * connection for this purpose. A refresh the service refuses, or tokens that cannot be decrypted (the key
     * changed), mark the connection NEEDS_RECONNECT. Trouble that may pass (service down) is thrown as a retryable
     * CalendarException.
     */
    @Transactional
    public Access accessFor(UUID userId) {
        Optional<CalendarConnection> found = connectionRepository.findAndLockByUser(userId, CalendarProvider.MICROSOFT);
        if (found.isEmpty()) {
            return Access.of(Access.Kind.NOT_CONNECTED);
        }
        CalendarConnection connection = found.get();
        if (!activeMember(connection.getTenantId(), userId)) {
            return Access.of(Access.Kind.NOT_CONNECTED);
        }
        if (connection.getStatus() != ConnectionStatus.ACTIVE) {
            return Access.of(Access.Kind.NEEDS_RECONNECT);
        }
        Instant now = clock.instant();
        try {
            Optional<String> cached = connection.usableAccessToken(now, TOKEN_MARGIN_SECONDS);
            if (cached.isPresent()) {
                return new Access(Access.Kind.READY, tokenCipher.decrypt(cached.get()));
            }
            String refreshToken =
                    tokenCipher.decrypt(connection.getRefreshTokenEncrypted().orElseThrow());
            Tokens tokens = calendarClient.refresh(refreshToken);
            connection.storeTokens(
                    tokens.refreshToken().map(tokenCipher::encrypt),
                    tokenCipher.encrypt(tokens.accessToken()),
                    now.plusSeconds(tokens.expiresInSeconds()));
            connectionRepository.flush();
            return new Access(Access.Kind.READY, tokens.accessToken());
        } catch (CalendarException e) {
            if (e.authFailed()) {
                return needsReconnect(connection);
            }
            throw e;
        } catch (IllegalArgumentException unreadable) {
            // Not made with the current key
            return needsReconnect(connection);
        }
    }

    /** The service refused an access token that looked good: forget it, the next use refreshes. */
    @Transactional
    public void dropAccessToken(UUID userId) {
        connectionRepository
                .findAndLockByUser(userId, CalendarProvider.MICROSOFT)
                .ifPresent(connection -> {
                    connection.forgetAccessToken();
                    connectionRepository.flush();
                });
    }

    private Access needsReconnect(CalendarConnection connection) {
        connection.markNeedsReconnect();
        connectionRepository.flush();
        return Access.of(Access.Kind.NEEDS_RECONNECT);
    }

    /** Whether the member still works for the business; a leaver's connection is not used any more. */
    private boolean activeMember(UUID tenantId, UUID userId) {
        return jdbcClient
                        .sql(
                                "select count(*) from tenant_memberships where tenant_id = ? and user_id = ? and status = 'ACTIVE'")
                        .params(tenantId, userId)
                        .query(Long.class)
                        .single()
                > 0;
    }

    private boolean available() {
        return tokenCipher.available()
                && calendarClient.available()
                && (calendarClient.local() || !publicBaseUrl.isBlank());
    }

    private void requireAvailable() {
        if (!available()) {
            throw new CrmException(ErrorCode.INTEGRATION_NOT_CONFIGURED);
        }
    }

    /** Absolute for Microsoft, which needs the registered address; relative is enough for the local stand-in. */
    private String redirectUri() {
        return publicBaseUrl + CALLBACK_PATH;
    }
}
