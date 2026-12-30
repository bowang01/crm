package nz.co.fernwork.crm.messaging.spi;

import java.util.Optional;

/**
 * A file part of a received mail, as read (docs/adr/0019): an attachment, or a picture shown inside the HTML
 * (inline, with a Content-ID the HTML points to as cid:). Not checked yet; the inbox keeps it only when ADR 0005
 * allows its type and its content looks like it.
 *
 * @param contentId the Content-ID without angle brackets
 */
public record MailFile(String name, Optional<String> contentId, boolean inline, byte[] content) {}
