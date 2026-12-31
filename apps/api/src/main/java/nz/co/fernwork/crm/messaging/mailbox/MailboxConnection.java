package nz.co.fernwork.crm.messaging.mailbox;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.messaging.spi.MailFolder;
import nz.co.fernwork.crm.shared.persistence.BaseEntity;

/**
 * The business mailbox of one tenant, read over IMAP and sent from over SMTP (docs/adr/0018). The app password is
 * stored encrypted; a disconnected row keeps none. The sync position of INBOX and the Sent folder lives here.
 */
@Entity
@Table(name = "mailbox_connections")
class MailboxConnection extends BaseEntity {

    @Enumerated(EnumType.STRING)
    @Column(name = "preset", nullable = false, length = 30)
    private MailboxPreset preset;

    @Column(name = "email_address", nullable = false, length = 256)
    private String emailAddress;

    @Column(name = "username", nullable = false, length = 256)
    private String username;

    @Column(name = "password_encrypted")
    private String passwordEncrypted;

    @Column(name = "imap_host", nullable = false, length = 255)
    private String imapHost;

    @Column(name = "imap_port", nullable = false)
    private int imapPort;

    @Enumerated(EnumType.STRING)
    @Column(name = "imap_security", nullable = false, length = 30)
    private MailSecurity imapSecurity;

    @Column(name = "smtp_host", nullable = false, length = 255)
    private String smtpHost;

    @Column(name = "smtp_port", nullable = false)
    private int smtpPort;

    @Enumerated(EnumType.STRING)
    @Column(name = "smtp_security", nullable = false, length = 30)
    private MailSecurity smtpSecurity;

    @Column(name = "sent_folder", length = 255)
    private String sentFolder;

    @Column(name = "inbox_uid_validity", nullable = false)
    private long inboxUidValidity;

    @Column(name = "inbox_last_uid", nullable = false)
    private long inboxLastUid;

    @Column(name = "sent_uid_validity")
    private Long sentUidValidity;

    @Column(name = "sent_last_uid")
    private Long sentLastUid;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private MailboxStatus status;

    @Column(name = "last_synced_at")
    private Instant lastSyncedAt;

    @Column(name = "last_error", length = 50)
    private String lastError;

    @Column(name = "connected_by_id", nullable = false)
    private UUID connectedById;

    @Column(name = "connected_at", nullable = false)
    private Instant connectedAt;

    protected MailboxConnection() {}

    /** A mailbox whose sign-in was just tried and worked; what is in it now counts as read. */
    static MailboxConnection connect(
            MailboxPreset preset,
            String emailAddress,
            MailServerSettings settings,
            String passwordEncrypted,
            MailServerProbe probe,
            UUID memberId,
            Instant now) {
        MailboxConnection connection = new MailboxConnection();
        connection.preset = preset;
        connection.emailAddress = emailAddress;
        connection.replace(settings, passwordEncrypted, probe, memberId, now);
        return connection;
    }

    /**
     * New servers or a new app password, tried and working. The folders keep their position when they are still
     * the same (same mailbox on the same server, same UIDVALIDITY), so no mail is read twice or skipped; otherwise
     * they start at their end.
     */
    void reconnect(
            MailboxPreset newPreset,
            String newEmailAddress,
            MailServerSettings settings,
            String newPasswordEncrypted,
            MailServerProbe probe,
            UUID memberId,
            Instant now) {
        boolean sameMailbox = newEmailAddress.equals(emailAddress)
                && settings.username().equals(username)
                && settings.imapHost().equals(imapHost);
        boolean sameInbox = sameMailbox && probe.inbox().uidValidity() == inboxUidValidity;
        boolean sameSent = sameMailbox
                && probe.sentFolder().equals(Optional.ofNullable(sentFolder))
                && probe.sent().map(SyncPosition::uidValidity).equals(Optional.ofNullable(sentUidValidity));
        SyncPosition keptInbox = position(MailFolder.INBOX).orElseThrow();
        Optional<SyncPosition> keptSent = position(MailFolder.SENT);
        this.preset = newPreset;
        this.emailAddress = newEmailAddress;
        replace(settings, newPasswordEncrypted, probe, memberId, now);
        if (sameInbox) {
            setPosition(MailFolder.INBOX, keptInbox);
        }
        if (sameSent) {
            keptSent.ifPresent(kept -> setPosition(MailFolder.SENT, kept));
        }
    }

    private void replace(
            MailServerSettings settings,
            String newPasswordEncrypted,
            MailServerProbe probe,
            UUID memberId,
            Instant now) {
        this.username = settings.username();
        this.passwordEncrypted = newPasswordEncrypted;
        this.imapHost = settings.imapHost();
        this.imapPort = settings.imapPort();
        this.imapSecurity = settings.imapSecurity();
        this.smtpHost = settings.smtpHost();
        this.smtpPort = settings.smtpPort();
        this.smtpSecurity = settings.smtpSecurity();
        this.sentFolder = probe.sentFolder().orElse(null);
        setPosition(MailFolder.INBOX, probe.inbox());
        this.sentUidValidity = probe.sent().map(SyncPosition::uidValidity).orElse(null);
        this.sentLastUid = probe.sent().map(SyncPosition::lastUid).orElse(null);
        this.status = MailboxStatus.ACTIVE;
        this.lastError = null;
        this.connectedById = memberId;
        this.connectedAt = now;
    }

    /** The server refused the password: syncing and sending stop until somebody reconnects. */
    void markNeedsReconnect(String code) {
        status = MailboxStatus.NEEDS_RECONNECT;
        lastError = code;
    }

    /** A sync that worked; a failure that was only for this run is forgotten. */
    void synced(Instant now) {
        lastSyncedAt = now;
        lastError = null;
    }

    /** A run that failed for a reason other than the password (server down, time-out); tried again next run. */
    void syncFailed(String code) {
        lastError = code;
    }

    /** Clears the password and hides the row; the mail already in the CRM stays. */
    void disconnect(Instant now) {
        passwordEncrypted = null;
        markDeleted(now);
    }

    Optional<SyncPosition> position(MailFolder folder) {
        if (folder == MailFolder.INBOX) {
            return Optional.of(new SyncPosition(inboxUidValidity, inboxLastUid));
        }
        if (sentFolder == null || sentUidValidity == null || sentLastUid == null) {
            return Optional.empty();
        }
        return Optional.of(new SyncPosition(sentUidValidity, sentLastUid));
    }

    void setPosition(MailFolder folder, SyncPosition position) {
        if (folder == MailFolder.INBOX) {
            inboxUidValidity = position.uidValidity();
            inboxLastUid = position.lastUid();
        } else {
            sentUidValidity = position.uidValidity();
            sentLastUid = position.lastUid();
        }
    }

    /** The servers and username, with the password the caller decrypted. */
    MailServerSettings settings(String password) {
        return new MailServerSettings(
                imapHost, imapPort, imapSecurity, smtpHost, smtpPort, smtpSecurity, username, password);
    }

    MailboxPreset getPreset() {
        return preset;
    }

    String getEmailAddress() {
        return emailAddress;
    }

    Optional<String> getPasswordEncrypted() {
        return Optional.ofNullable(passwordEncrypted);
    }

    Optional<String> getSentFolder() {
        return Optional.ofNullable(sentFolder);
    }

    MailboxStatus getStatus() {
        return status;
    }

    Optional<Instant> getLastSyncedAt() {
        return Optional.ofNullable(lastSyncedAt);
    }

    Optional<String> getLastError() {
        return Optional.ofNullable(lastError);
    }

    Instant getConnectedAt() {
        return connectedAt;
    }

    String getUsername() {
        return username;
    }

    String getImapHost() {
        return imapHost;
    }

    int getImapPort() {
        return imapPort;
    }

    MailSecurity getImapSecurity() {
        return imapSecurity;
    }

    String getSmtpHost() {
        return smtpHost;
    }

    int getSmtpPort() {
        return smtpPort;
    }

    MailSecurity getSmtpSecurity() {
        return smtpSecurity;
    }
}
