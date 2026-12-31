package nz.co.fernwork.crm.messaging.mailbox;

import java.time.Clock;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;
import nz.co.fernwork.crm.messaging.mailbox.dto.ConnectMailboxRequest;
import nz.co.fernwork.crm.messaging.mailbox.dto.MailboxResponse;
import nz.co.fernwork.crm.shared.audit.AuditLogService;
import nz.co.fernwork.crm.shared.crypto.TokenCipher;
import nz.co.fernwork.crm.shared.security.CurrentMember;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import nz.co.fernwork.crm.shared.security.Permission;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Connects, reconnects and disconnects the business mailbox (docs/adr/0018). Settings managers change it; every
 * inbox user can see whether it works. The sign-in is tried before anything is saved, outside a transaction, so
 * no database connection waits for a mail server.
 */
@Service
public class MailboxConnectionService {

    static final String TABLE = "mailbox_connections";

    private final MailboxConnectionRepository connectionRepository;
    private final MailServerClient mailServerClient;
    private final MailHostGuard hostGuard;
    private final ConnectAttemptLimiter attemptLimiter;
    private final TokenCipher tokenCipher;
    private final AuditLogService auditLogService;
    private final CurrentUser currentUser;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;

    MailboxConnectionService(
            MailboxConnectionRepository connectionRepository,
            MailServerClient mailServerClient,
            MailHostGuard hostGuard,
            ConnectAttemptLimiter attemptLimiter,
            TokenCipher tokenCipher,
            AuditLogService auditLogService,
            CurrentUser currentUser,
            PlatformTransactionManager transactionManager,
            Clock clock) {
        this.connectionRepository = connectionRepository;
        this.mailServerClient = mailServerClient;
        this.hostGuard = hostGuard;
        this.attemptLimiter = attemptLimiter;
        this.tokenCipher = tokenCipher;
        this.auditLogService = auditLogService;
        this.currentUser = currentUser;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public MailboxResponse status() {
        currentUser.require(Permission.USE_INBOX);
        return connectionRepository
                .findCurrent()
                .map(this::response)
                .orElseGet(() -> MailboxResponse.none(tokenCipher.available()));
    }

    /** Tries the sign-in, then stores the mailbox; what is in it now counts as read (no history). */
    public MailboxResponse connect(ConnectMailboxRequest request) {
        CurrentMember member = currentUser.require(Permission.MANAGE_SETTINGS);
        if (!tokenCipher.available()) {
            throw new CrmException(ErrorCode.INTEGRATION_NOT_CONFIGURED, "No key to store the password");
        }
        MailServerSettings settings = settings(request);
        attemptLimiter.hit(member.tenantId());
        MailServerProbe probe;
        try {
            hostGuard.check(settings);
            probe = mailServerClient.probe(settings);
        } catch (MailServerException e) {
            throw new CrmException(ErrorCode.MAILBOX_SIGN_IN_FAILED, e.code());
        }
        String encrypted = tokenCipher.encrypt(settings.password());
        String address = request.emailAddress().strip().toLowerCase(Locale.ROOT);
        Instant now = clock.instant();
        return transactionTemplate.execute(status -> {
            MailboxConnection connection = connectionRepository
                    .findAndLockCurrent()
                    .map(existing -> {
                        existing.reconnect(request.preset(), address, settings, encrypted, probe, member.userId(), now);
                        return existing;
                    })
                    .orElseGet(() -> connectionRepository.save(MailboxConnection.connect(
                            request.preset(), address, settings, encrypted, probe, member.userId(), now)));
            connectionRepository.flush();
            auditLogService.recordConnection(member.userId(), true, TABLE, connection.getId());
            return response(connection);
        });
    }

    /** Forgets the password; the mail already in the CRM stays, and email goes out from the platform again. */
    @Transactional
    public void disconnect() {
        CurrentMember member = currentUser.require(Permission.MANAGE_SETTINGS);
        connectionRepository.findAndLockCurrent().ifPresent(connection -> {
            connection.disconnect(clock.instant());
            connectionRepository.flush();
            auditLogService.recordConnection(member.userId(), false, TABLE, connection.getId());
        });
    }

    /** The servers to sign in to: Gmail's for GMAIL, the entered ones (all required) for OTHER. */
    static MailServerSettings settings(ConnectMailboxRequest request) {
        String username = request.username()
                .map(String::strip)
                .filter(name -> !name.isEmpty())
                .orElse(request.emailAddress().strip());
        String password = request.password().strip();
        if (request.preset() == MailboxPreset.GMAIL) {
            // Google shows app passwords in groups of four with spaces; it accepts them either way
            return MailServerSettings.gmail(username, password.replace(" ", ""));
        }
        return new MailServerSettings(
                host(request.imapHost()),
                request.imapPort().orElseThrow(() -> missing("imapPort")),
                request.imapSecurity().orElseThrow(() -> missing("imapSecurity")),
                host(request.smtpHost()),
                request.smtpPort().orElseThrow(() -> missing("smtpPort")),
                request.smtpSecurity().orElseThrow(() -> missing("smtpSecurity")),
                username,
                password);
    }

    private static String host(Optional<String> host) {
        String value = host.map(String::strip).orElse("").toLowerCase(Locale.ROOT);
        if (!value.matches("[a-z0-9]([a-z0-9-]*[a-z0-9])?(\\.[a-z0-9]([a-z0-9-]*[a-z0-9])?)*")) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "A server name is needed");
        }
        return value;
    }

    private static CrmException missing(String field) {
        return new CrmException(ErrorCode.VALIDATION_FAILED, field + " is needed for another mail host");
    }

    private MailboxResponse response(MailboxConnection connection) {
        return new MailboxResponse(
                tokenCipher.available(),
                true,
                Optional.of(connection.getPreset()),
                Optional.of(connection.getEmailAddress()),
                Optional.of(connection.getUsername()),
                Optional.of(connection.getImapHost()),
                Optional.of(connection.getImapPort()),
                Optional.of(connection.getImapSecurity()),
                Optional.of(connection.getSmtpHost()),
                Optional.of(connection.getSmtpPort()),
                Optional.of(connection.getSmtpSecurity()),
                Optional.of(connection.getSentFolder().isPresent()),
                Optional.of(connection.getStatus()),
                connection.getLastSyncedAt(),
                connection.getLastError(),
                Optional.of(connection.getConnectedAt()));
    }
}
