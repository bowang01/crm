package nz.co.fernwork.crm.messaging.spi;

/** Where the mail of a conversation arrives (docs/adr/0011-conversations-mailboxes-and-pool-assignment.md). */
public enum Mailbox {
    /** The business's inbox address and the platform addresses. */
    SHARED,
    /** One member's connected Microsoft 365 mailbox (Sprint 17). */
    PERSONAL
}
