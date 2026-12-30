package nz.co.fernwork.crm.messaging.mailbox;

import java.util.Optional;

/**
 * What a trial sign-in found: INBOX and, when the server flags one, the Sent folder, each at its current end
 * (docs/adr/0018: no history).
 */
record MailServerProbe(SyncPosition inbox, Optional<String> sentFolder, Optional<SyncPosition> sent) {}
