package nz.co.fernwork.crm.messaging.provider;

/**
 * Sends one SMS through an outside provider (docs/adr/0007-email-sms-and-inbox.md). Implementations never
 * log the number or the text.
 */
public interface SmsSender {

    /** Hands the SMS to the provider and returns the id the provider gave it. */
    String send(OutgoingSms sms);

    /** An SMS: the sender name shown to the person, the number in international form and the text. */
    record OutgoingSms(String fromName, String to, String body) {}
}
