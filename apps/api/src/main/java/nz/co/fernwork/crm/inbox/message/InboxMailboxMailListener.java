package nz.co.fernwork.crm.inbox.message;

import java.time.Clock;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import nz.co.fernwork.crm.messaging.spi.FetchedMail;
import nz.co.fernwork.crm.messaging.spi.MailboxMailListener;
import nz.co.fernwork.crm.tenancy.spi.TenantWorkService;
import org.springframework.data.domain.Limit;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Puts the mail the business mailbox sync reads into the inbox (docs/adr/0018). INBOX mail is stored like mail
 * through the webhook; mail written in the mailbox itself is shown on the business side of its conversation.
 * Mail among colleagues only is left out.
 */
@Component
class InboxMailboxMailListener implements MailboxMailListener {

    private final InboundMailService inboundMailService;
    private final InboxMessageRepository inboxMessageRepository;
    private final TenantWorkService tenantWorkService;
    private final JdbcClient jdbcClient;
    private final Clock clock;

    InboxMailboxMailListener(
            InboundMailService inboundMailService,
            InboxMessageRepository inboxMessageRepository,
            TenantWorkService tenantWorkService,
            JdbcClient jdbcClient,
            Clock clock) {
        this.inboundMailService = inboundMailService;
        this.inboxMessageRepository = inboxMessageRepository;
        this.tenantWorkService = tenantWorkService;
        this.jdbcClient = jdbcClient;
        this.clock = clock;
    }

    @Override
    public void received(UUID tenantId, FetchedMail mail, long uidValidity) {
        Optional<String> from = mail.fromEmail();
        if (from.isEmpty()) {
            return;
        }
        inboundMailService.storeFromMailbox(
                tenantId,
                MailboxMail.received(
                        mail, from.get(), MailboxMail.placeId("INBOX", uidValidity, mail.uid()), clock.instant()),
                uidValidity,
                mail.uid());
    }

    @Override
    public void written(UUID tenantId, String mailboxAddress, FetchedMail mail, long uidValidity) {
        Set<String> members = tenantWorkService.inTenant(tenantId, () -> memberEmails(tenantId));
        Optional<String> to = MailboxMail.outsideRecipient(mail, mailboxAddress, members);
        if (to.isEmpty()) {
            return;
        }
        inboundMailService.storeWrittenInMailbox(
                tenantId,
                MailboxMail.received(
                        mail, mailboxAddress, MailboxMail.placeId("SENT", uidValidity, mail.uid()), clock.instant()),
                to.get(),
                uidValidity,
                mail.uid());
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public List<SeenPending> seenPending(int max) {
        return inboxMessageRepository.findSeenPending(Limit.of(max)).stream()
                .filter(message -> message.getMailboxUid().isPresent()
                        && message.getMailboxUidValidity().isPresent())
                .map(message -> new SeenPending(
                        message.getId(),
                        message.getMailboxUidValidity().get(),
                        message.getMailboxUid().get()))
                .toList();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void seenDone(List<SeenPending> done) {
        Collection<UUID> ids = done.stream().map(SeenPending::messageId).toList();
        if (!ids.isEmpty()) {
            inboxMessageRepository.findAllByIds(ids).forEach(InboxMessage::seenInMailbox);
        }
    }

    /** The addresses of the business's members, lowercase. Plain SQL on the tenant's memberships. */
    private Set<String> memberEmails(UUID tenantId) {
        return new HashSet<>(
                jdbcClient.sql("""
                        select lower(u.email) from tenant_memberships m join users u on u.id = m.user_id
                        where m.tenant_id = ? and m.deleted_at is null
                        """).params(tenantId).query(String.class).list());
    }
}
