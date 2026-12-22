package nz.co.fernwork.crm.inbox.message;

/** The lists of the inbox (docs/domain-model.md, "Conversations and personal mailboxes"). */
public enum InboxList {
    /** Linked conversations the member owns, for every member. */
    ASSIGNED,
    /** Conversations of the shared mailbox, for members with the switch "use the inbox". */
    SHARED
}
