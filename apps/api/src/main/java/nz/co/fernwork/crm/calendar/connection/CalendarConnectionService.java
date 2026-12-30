package nz.co.fernwork.crm.calendar.connection;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.activities.spi.MeetingCalendarService;
import nz.co.fernwork.crm.calendar.connection.dto.CalendarConnectionResponse;
import nz.co.fernwork.crm.calendar.provider.CalendarClient;
import nz.co.fernwork.crm.calendar.provider.CalendarClient.Tokens;
import nz.co.fernwork.crm.calendar.provider.CalendarClients;
import nz.co.fernwork.crm.calendar.provider.CalendarException;
import nz.co.fernwork.crm.calendar.provider.CalendarProvider;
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
 * Connects and disconnects the signed-in member's calendar, Outlook or Google Calendar, and gives the sync job a
 * working access token (docs/adr/0009, docs/adr/0018). A member has one calendar connection: connecting the other
 * provider disconnects the first. Nobody can see or use another member's connection: every method works for the signed-in
 * member, except {@link #accessFor} and {@link #dropAccessToken}, which the sync job calls for the owner of a
 * meeting inside the tenant.
 */
@Service
public class CalendarConnectionService {

    /** An access token is renewed when it has less than this left. */
    static final long TOKEN_MARGIN_SECONDS = 120;

    private final CalendarConnectionRepository connectionRepository;
    private final CalendarClients calendarClients;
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
            CalendarClients calendarClients,
            TokenCipher tokenCipher,
            MeetingCalendarService meetingCalendarService,
            AuditLogService auditLogService,
            CurrentUser currentUser,
            JdbcClient jdbcClient,
            PlatformTransactionManager transactionManager,
            Clock clock,
            @Value("${crm.public-base-url:}") String publicBaseUrl) {
        this.connectionRepository = connectionRepository;
        this.calendarClients = calendarClients;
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
        Optional<CalendarConnection> connection = connectionRepository.findByUser(member.userId());
        return new CalendarConnectionResponse(
                available(CalendarProvider.MICROSOFT),
                available(CalendarProvider.GOOGLE),
                calendarClients.of(CalendarProvider.MICROSOFT).local(),
                calendarClients.of(CalendarProvider.GOOGLE).local(),
                connection.isPresent(),
                connection.map(CalendarConnection::getProvider),
                connection.map(CalendarConnection::getStatus),
                connection.flatMap(CalendarConnection::getAccountEmail));
    }

    /** The first step of connecting: where to send the member, and the secrets to keep in their session. */
    /**
     * @param startedBy the business and member who started, kept in the session: the callback is refused when the
     *     member switched business in the meantime
     */
    public record Started(String authorizationUrl, String state, String codeVerifier, String startedBy) {}

    public Started begin(CalendarProvider provider) {
        CurrentMember member = currentUser.requireMember();
        requireAvailable(provider);
        String state = Pkce.randomToken();
        String verifier = Pkce.randomToken();
        return new Started(
                calendarClients.of(provider).authorizationUrl(redirectUri(provider), state, Pkce.challenge(verifier)),
                state,
                verifier,
                startedBy(member));
    }

    private static String startedBy(CurrentMember member) {
        return member.tenantId() + "/" + member.userId();
    }

    /**
     * The second step: the service sent the member back with a code. The tokens are fetched first, so no database
     * connection waits for the service, and then stored, encrypted, in one transaction. A connection to the other
     * provider is ended first; its meetings no longer point at its events, which stay there.
     */
    public void complete(CalendarProvider provider, String code, String codeVerifier, String startedBy) {
        CurrentMember member = currentUser.requireMember();
        if (!startedBy(member).equals(startedBy)) {
            throw new CrmException(ErrorCode.FORBIDDEN, "Started in another business or by another member");
        }
        requireAvailable(provider);
        Tokens tokens = calendarClients.of(provider).exchangeCode(code, redirectUri(provider), codeVerifier);
        String refreshToken =
                tokens.refreshToken().orElseThrow(() -> new CalendarException(CalendarException.AUTH, false));
        Instant now = clock.instant();
        String refreshEncrypted = tokenCipher.encrypt(refreshToken);
        String accessEncrypted = tokenCipher.encrypt(tokens.accessToken());
        Instant expiresAt = now.plusSeconds(tokens.expiresInSeconds());
        transactionTemplate.executeWithoutResult(status -> {
            Optional<CalendarConnection> current = connectionRepository.findAndLockByUser(member.userId());
            if (current.isPresent() && current.get().getProvider() != provider) {
                end(member, current.get());
                current = Optional.empty();
            }
            CalendarConnection connection = current.map(existing -> {
                        existing.reconnect(tokens.accountEmail(), refreshEncrypted, accessEncrypted, expiresAt, now);
                        return existing;
                    })
                    .orElseGet(() -> connectionRepository.save(CalendarConnection.connect(
                            member.userId(),
                            provider,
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

    /** Removes the stored tokens; events already in the calendar stay. */
    @Transactional
    public void disconnect() {
        CurrentMember member = currentUser.requireMember();
        connectionRepository.findAndLockByUser(member.userId()).ifPresent(connection -> end(member, connection));
    }

    private void end(CurrentMember member, CalendarConnection connection) {
        connection.disconnect(clock.instant());
        connectionRepository.flush();
        auditLogService.recordConnection(member.userId(), false, "calendar_connections", connection.getId());
        meetingCalendarService.detachUser(member.userId());
    }

    /** What the sync job gets for the owner of a meeting: a token of their calendar, and whose calendar it is. */
    public record Access(Kind kind, String token, Optional<CalendarProvider> provider) {
        public enum Kind {
            READY,
            NOT_CONNECTED,
            NEEDS_RECONNECT
        }

        static Access of(Kind kind) {
            return new Access(kind, "", Optional.empty());
        }

        static Access ready(String token, CalendarProvider provider) {
            return new Access(Kind.READY, token, Optional.of(provider));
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
        Optional<CalendarConnection> found = connectionRepository.findAndLockByUser(userId);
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
                return Access.ready(tokenCipher.decrypt(cached.get()), connection.getProvider());
            }
            String refreshToken =
                    tokenCipher.decrypt(connection.getRefreshTokenEncrypted().orElseThrow());
            Tokens tokens = calendarClients.of(connection.getProvider()).refresh(refreshToken);
            connection.storeTokens(
                    tokens.refreshToken().map(tokenCipher::encrypt),
                    tokenCipher.encrypt(tokens.accessToken()),
                    now.plusSeconds(tokens.expiresInSeconds()));
            connectionRepository.flush();
            return Access.ready(tokens.accessToken(), connection.getProvider());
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
        connectionRepository.findAndLockByUser(userId).ifPresent(connection -> {
            connection.forgetAccessToken();
            connectionRepository.flush();
        });
    }

    /**
     * The tenants with a working Google connection, for the job that reads changes back (docs/adr/0020). Reads
     * tenant ids only, across all tenants (the reviewed exception of the recurring jobs in docs/architecture.md).
     */
    public List<UUID> tenantsWithGoogleConnections() {
        return jdbcClient.sql("""
                        select distinct c.tenant_id from calendar_connections c
                        where c.provider = 'GOOGLE' and c.status = 'ACTIVE' and c.deleted_at is null
                          and c.tenant_id in (select id from tenants where deleted_at is null and status <> 'SUSPENDED')
                        """).query(UUID.class).list();
    }

    /** The members of the current tenant whose Google calendar is read back. Runs inside the tenant (the job). */
    @Transactional(readOnly = true)
    public List<UUID> googleUsersToPull() {
        return connectionRepository.findUsersByProviderAndStatus(CalendarProvider.GOOGLE, ConnectionStatus.ACTIVE);
    }

    /** Where reading the member's changes starts: their sync token, empty for a full list. */
    @Transactional(readOnly = true)
    public Optional<String> syncTokenFor(UUID userId) {
        return connectionRepository
                .findByUser(userId)
                .filter(connection -> connection.getProvider() == CalendarProvider.GOOGLE)
                .flatMap(CalendarConnection::getSyncToken);
    }

    /**
     * Keeps the token after the changes up to it were stored. {@code readSince} is when this read started: a
     * connection made again after it gets no token of the old one.
     */
    @Transactional
    public void storeSyncToken(UUID userId, String token, Instant readSince) {
        connectionRepository.findAndLockByUser(userId).ifPresent(connection -> {
            connection.storeSyncToken(token, readSince, clock.instant());
            connectionRepository.flush();
        });
    }

    /** Google refused the token: the next read lists everything again. */
    @Transactional
    public void clearSyncToken(UUID userId) {
        connectionRepository.findAndLockByUser(userId).ifPresent(connection -> {
            connection.clearSyncToken();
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

    private boolean available(CalendarProvider provider) {
        CalendarClient client = calendarClients.of(provider);
        return tokenCipher.available() && client.available() && (client.local() || !publicBaseUrl.isBlank());
    }

    private void requireAvailable(CalendarProvider provider) {
        if (!available(provider)) {
            throw new CrmException(ErrorCode.INTEGRATION_NOT_CONFIGURED);
        }
    }

    /**
     * Where the provider sends the member back: absolute, because the provider needs the registered address;
     * relative is enough for the local stand-in.
     */
    private String redirectUri(CalendarProvider provider) {
        return publicBaseUrl + callbackPath(provider);
    }

    /** The callback address of a provider, as the controller maps it. */
    static String callbackPath(CalendarProvider provider) {
        return provider == CalendarProvider.GOOGLE
                ? "/api/v1/integrations/google/callback"
                : "/api/v1/integrations/microsoft/callback";
    }
}
