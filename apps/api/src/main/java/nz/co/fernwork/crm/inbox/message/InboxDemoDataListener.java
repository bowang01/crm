package nz.co.fernwork.crm.inbox.message;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.inbox.message.InboxMessage.Received;
import nz.co.fernwork.crm.inbox.message.dto.LinkConversationRequest;
import nz.co.fernwork.crm.messaging.spi.InboxConversationService;
import nz.co.fernwork.crm.tenancy.spi.DemoData;
import nz.co.fernwork.crm.tenancy.spi.DemoData.Contact;
import nz.co.fernwork.crm.tenancy.spi.DemoDataListener;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * The demo business's inbox (docs/adr/0024): conversations with customers about open leads and won projects, filed
 * on them as a member links them, and new mail in the shared inbox that nobody has linked yet. Written in the
 * reset's transaction, not through InboundMailService, which stores each mail in a transaction of its own. The
 * business's answers are stored as mail written in its mailbox, so each one is dated between the mails it answers;
 * no mailbox is connected, so nothing is read from or marked in one.
 */
@Component
@Order(60)
class InboxDemoDataListener implements DemoDataListener {

    /** The business's own address, as in its company details. */
    private static final String BUSINESS = "hello@demo.example.com";

    /** Stands for the mailbox the answers were written in; no mailbox has it. */
    private static final long DEMO_UID_VALIDITY = 1L;

    private final InboxConversationService inboxConversationService;
    private final InboxMessageRepository inboxMessageRepository;
    private final InboxThreadService inboxThreadService;

    InboxDemoDataListener(
            InboxConversationService inboxConversationService,
            InboxMessageRepository inboxMessageRepository,
            InboxThreadService inboxThreadService) {
        this.inboxConversationService = inboxConversationService;
        this.inboxMessageRepository = inboxMessageRepository;
        this.inboxThreadService = inboxThreadService;
    }

    /** One mail of a conversation: from the person (in) or the business (out), days from today. */
    private record Mail(boolean in, int day, int hour, int minute, String body) {}

    @Override
    public void makeDemoData(DemoData data) {
        List<UUID> leads = data.ids(DemoData.OPEN_LEAD);
        List<UUID> projects = data.ids(DemoData.WON_PROJECT);
        long[] uid = {0};

        onRecord(
                data,
                leads.get(leads.size() - 1),
                Kind.LEAD,
                "Question about the quote",
                false,
                uid,
                new Mail(
                        true,
                        -3,
                        9,
                        12,
                        "Hi there,\n\nThanks for the quote. Does the price include taking away the old materials,"
                                + " or is that extra?\n\nCheers"),
                new Mail(
                        false,
                        -3,
                        14,
                        30,
                        "Hi,\n\nYes, taking everything away and the skip are included in the price.\n\n"
                                + "Kind regards,\nFernwork Demo Builders"),
                new Mail(
                        true,
                        -1,
                        8,
                        5,
                        "Great, thank you. One more thing: how long would the work take, and could you"
                                + " start before the end of the month?"));
        onRecord(
                data,
                leads.get(leads.size() - 2),
                Kind.LEAD,
                "Going ahead with option B",
                true,
                uid,
                new Mail(
                        true,
                        -4,
                        16,
                        0,
                        "Hello,\n\nWe like the quote but it is a bit above our budget. Is there anything we could"
                                + " leave out to bring the price down?"),
                new Mail(
                        false,
                        -4,
                        17,
                        10,
                        "Hi,\n\nThanks for coming back to us. We could keep the existing fittings where they are in"
                                + " good shape, which saves about ten per cent. Let us know and we will update the"
                                + " quote.\n\nKind regards,\nFernwork Demo Builders"),
                new Mail(
                        true,
                        -2,
                        9,
                        30,
                        "That sounds good, we are happy to go ahead on that basis. Please send the updated"
                                + " quote."));
        onRecord(
                data,
                leads.getFirst(),
                Kind.LEAD,
                "Photos and a few questions",
                false,
                uid,
                new Mail(
                        true,
                        -1,
                        19,
                        40,
                        "Hi,\n\nI sent an enquiry through your website yesterday. Is someone able to come and"
                                + " have a look this week? Mornings suit us best.\n\nThanks"));
        onRecord(
                data,
                projects.getFirst(),
                Kind.PROJECT,
                "Start date",
                true,
                uid,
                new Mail(
                        true,
                        -2,
                        7,
                        30,
                        "Morning,\n\nJust checking when you are planning to start, so we can move the car out"
                                + " of the garage."),
                new Mail(
                        false,
                        -2,
                        10,
                        15,
                        "Good morning,\n\nThe team will be there on Monday at 7:30. Thanks for clearing the"
                                + " garage.\n\nKind regards,\nFernwork Demo Builders"),
                new Mail(true, -2, 11, 2, "Perfect, see you then."));
        onRecord(
                data,
                projects.get(1 % projects.size()),
                Kind.PROJECT,
                "Access tomorrow",
                false,
                uid,
                new Mail(
                        true,
                        0,
                        7,
                        45,
                        "Hi,\n\nWe will be out tomorrow. The key is in the lockbox by the back door, code 0000."
                                + " Please lock up when you leave."));

        unlinked(
                data,
                "hannah.moore@example.com",
                "Hannah Moore",
                "Quote for a new deck",
                false,
                new Mail(
                        true,
                        0,
                        6,
                        50,
                        "Hi,\n\nWe are after a quote for a new deck of about 30 square metres at the back of the"
                                + " house. Could someone come out next week?\n\nHannah"));
        unlinked(
                data,
                "tom.ellis@example.com",
                "Tom Ellis",
                "Fence damaged in the storm",
                false,
                new Mail(
                        true,
                        -1,
                        13,
                        20,
                        "Hello,\n\nPart of our boundary fence came down in the storm on the weekend. Do you do"
                                + " repairs like this, and how soon could you come?\n\nTom"));
        unlinked(
                data,
                "orders@supplier.example.com",
                "Example Timber Supplies",
                "Your order is ready for pickup",
                true,
                new Mail(
                        true,
                        -1,
                        10,
                        0,
                        "Kia ora,\n\nYour order of treated pine is ready for pickup from the yard. Please bring"
                                + " the order number with you.\n\nExample Timber Supplies"));
    }

    private enum Kind {
        LEAD,
        PROJECT
    }

    /** A conversation with the person behind a lead or project, linked to it by the Admin. */
    private void onRecord(
            DemoData data, UUID recordId, Kind kind, String subject, boolean read, long[] uid, Mail... mails) {
        Contact person = data.contactOf(recordId).orElseThrow();
        UUID conversationId = write(data, person.email(), person.name(), subject, uid, mails);
        inboxThreadService.link(
                conversationId,
                new LinkConversationRequest(
                        Optional.empty(),
                        kind == Kind.LEAD ? Optional.of(recordId) : Optional.empty(),
                        kind == Kind.PROJECT ? Optional.of(recordId) : Optional.empty()));
        if (read) {
            inboxThreadService.markRead(conversationId);
        }
    }

    /** Mail in the shared inbox from somebody who is no customer yet. */
    private void unlinked(DemoData data, String email, String name, String subject, boolean read, Mail... mails) {
        UUID conversationId = write(data, email, name, subject, new long[] {0}, mails);
        if (read) {
            inboxThreadService.markRead(conversationId);
        }
    }

    private UUID write(DemoData data, String email, String name, String subject, long[] uid, Mail... mails) {
        Optional<UUID> conversation = Optional.empty();
        List<String> earlier = new ArrayList<>();
        for (Mail mail : mails) {
            Instant at = data.at(mail.day(), mail.hour(), mail.minute());
            String messageId = "<demo-" + UUID.randomUUID() + "@" + "demo.example.com>";
            String subjectLine = earlier.isEmpty() ? subject : "Re: " + subject;
            Received received = new Received(
                    mail.in() ? email : BUSINESS,
                    mail.in() ? Optional.of(name) : Optional.of("Fernwork Demo Builders"),
                    Optional.of(subjectLine),
                    mail.body(),
                    List.of(),
                    messageId,
                    at,
                    earlier.isEmpty() ? Optional.empty() : Optional.of(earlier.getLast()),
                    List.copyOf(earlier),
                    Optional.empty(),
                    List.of());
            UUID conversationId = inboxConversationService.received(
                    conversation,
                    email,
                    mail.in() ? Optional.of(name) : Optional.empty(),
                    Optional.of(subjectLine),
                    at);
            InboxMessage message = mail.in()
                    ? InboxMessage.receive(received, Optional.empty(), conversationId)
                    : InboxMessage.sentFromMailbox(received, email, conversationId, DEMO_UID_VALIDITY, ++uid[0]);
            inboxMessageRepository.save(message);
            inboxMessageRepository.flush();
            conversation = Optional.of(conversationId);
            earlier.add(messageId);
        }
        return conversation.orElseThrow();
    }
}
