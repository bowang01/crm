package nz.co.fernwork.crm.messaging.mailbox;

import jakarta.mail.Address;
import jakarta.mail.BodyPart;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.Multipart;
import jakarta.mail.Part;
import jakarta.mail.Session;
import jakarta.mail.internet.AddressException;
import jakarta.mail.internet.ContentType;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.InternetHeaders;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeUtility;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Properties;
import nz.co.fernwork.crm.messaging.spi.FetchedMail;
import nz.co.fernwork.crm.messaging.spi.MailFile;
import nz.co.fernwork.crm.shared.mail.EmailHtml;

/**
 * Reads a raw message from the business mailbox into a {@link FetchedMail} (docs/adr/0018): the plain text (or
 * the HTML as text), attachment names, the thread headers, the flags that make mail unwanted, and for a delivery
 * report the Message-IDs it reports on. Never throws for a strange message: what cannot be read stays empty.
 */
final class MailParser {

    /** No more of the text is read; the inbox keeps less. */
    static final int MAX_TEXT = 100_000;

    static final int MAX_ATTACHMENTS = 20;

    /** One file is read up to this size; a larger one is kept as a name only (ADR 0005). */
    static final int MAX_FILE_BYTES = 20 * 1024 * 1024;

    /** The files of one mail together are read up to this size (docs/adr/0019). */
    static final long MAX_FILES_BYTES = 25L * 1024 * 1024;

    private static final int MAX_DEPTH = 10;

    private static final Session SESSION = Session.getInstance(new Properties());

    private MailParser() {}

    static FetchedMail parse(long uid, byte[] raw, boolean headersOnly) {
        MimeMessage message;
        try {
            message = new MimeMessage(SESSION, new ByteArrayInputStream(raw));
        } catch (MessagingException e) {
            return empty(uid);
        }
        Content content = new Content();
        Optional<List<String>> bounce = Optional.empty();
        if (!headersOnly) {
            walk(message, content, 0);
            // Only a report from a mail system counts: anybody can write a report naming a Message-ID they received
            if (isReport(message) && fromMailSystem(message)) {
                bounce = Optional.of(content.reportedIds);
            }
        }
        Optional<InternetAddress> from = first(addresses(message, "From"));
        return new FetchedMail(
                uid,
                headersOnly,
                from.map(address -> address.getAddress().toLowerCase(Locale.ROOT)),
                from.map(InternetAddress::getPersonal).map(String::strip).filter(name -> !name.isEmpty()),
                first(addresses(message, "Reply-To"))
                        .map(address -> address.getAddress().toLowerCase(Locale.ROOT)),
                emails(addresses(message, "To")),
                emails(addresses(message, "Cc")),
                header(message, "Subject")
                        .map(MailParser::decode)
                        .map(String::strip)
                        .filter(text -> !text.isEmpty()),
                content.text(),
                List.copyOf(content.attachments),
                header(message, "Message-ID").map(String::strip).filter(id -> !id.isEmpty()),
                sentDate(message),
                header(message, "In-Reply-To").orElse(""),
                header(message, "References").orElse(""),
                header(message, "X-Spam-Status")
                                .map(value ->
                                        value.strip().toLowerCase(Locale.ROOT).startsWith("yes"))
                                .orElse(false)
                        || header(message, "X-Spam-Flag")
                                .map(value -> value.strip().equalsIgnoreCase("yes"))
                                .orElse(false),
                header(message, "Auto-Submitted")
                        .map(value -> !value.strip().equalsIgnoreCase("no"))
                        .orElse(false),
                header(message, "Precedence")
                        .map(value -> value.strip().toLowerCase(Locale.ROOT))
                        .map(value -> value.equals("bulk") || value.equals("junk"))
                        .orElse(false),
                bounce,
                content.html.isEmpty() ? Optional.empty() : Optional.of(content.html.toString()),
                List.copyOf(content.files));
    }

    /** What the walk over the parts found. */
    private static final class Content {
        private final StringBuilder plain = new StringBuilder();
        private final StringBuilder html = new StringBuilder();
        private final List<String> attachments = new ArrayList<>();
        private final List<MailFile> files = new ArrayList<>();
        private final List<String> reportedIds = new ArrayList<>();
        private long fileBytes;

        /** Reads the file part when it fits the limits; otherwise only its name is kept. */
        void addFile(Part part, String name, Optional<String> contentId, boolean inline) {
            if (files.size() + attachments.size() >= MAX_ATTACHMENTS) {
                return;
            }
            byte[] read;
            try (InputStream in = part.getInputStream()) {
                read = in.readNBytes(MAX_FILE_BYTES + 1);
            } catch (MessagingException | IOException | RuntimeException e) {
                attachments.add(name);
                return;
            }
            if (read.length == 0 || read.length > MAX_FILE_BYTES || fileBytes + read.length > MAX_FILES_BYTES) {
                attachments.add(name);
                return;
            }
            fileBytes += read.length;
            files.add(new MailFile(name, contentId, inline, read));
        }

        String text() {
            String text = plain.isEmpty() ? EmailHtml.toText(html.toString()) : plain.toString();
            text = text.replace("\r\n", "\n").strip();
            return text.length() > MAX_TEXT ? text.substring(0, MAX_TEXT) : text;
        }
    }

    private static void walk(Part part, Content content, int depth) {
        if (depth > MAX_DEPTH) {
            return;
        }
        try {
            String type = baseType(part);
            Optional<String> fileName = fileName(part);
            boolean attachment = Part.ATTACHMENT.equalsIgnoreCase(part.getDisposition()) || fileName.isPresent();
            if (type.startsWith("multipart/")) {
                Multipart multipart = (Multipart) part.getContent();
                for (int i = 0; i < multipart.getCount(); i++) {
                    BodyPart child = multipart.getBodyPart(i);
                    walk(child, content, depth + 1);
                }
            } else if (type.equals("message/rfc822") && depth > 0) {
                // The mail a delivery report returns, or a forwarded mail: only its Message-ID counts
                if (part.getContent() instanceof MimeMessage inner) {
                    header(inner, "Message-ID").map(String::strip).ifPresent(content.reportedIds::add);
                }
                if (content.attachments.size() < MAX_ATTACHMENTS) {
                    content.attachments.add(fileName.orElse("message.eml"));
                }
            } else if (type.equals("text/rfc822-headers")) {
                InternetHeaders headers = new InternetHeaders(new ByteArrayInputStream(bytes(part)));
                Optional.ofNullable(headers.getHeader("Message-ID", null))
                        .map(String::strip)
                        .ifPresent(content.reportedIds::add);
            } else if (attachment
                    || (type.startsWith("image/") && contentId(part).isPresent())) {
                String name = fileName.orElseGet(() -> "image." + type.substring("image/".length()));
                Optional<String> contentId = contentId(part);
                // A picture the HTML shows by its Content-ID, unless the sender marked it as an attachment
                boolean inline = contentId.isPresent()
                        && type.startsWith("image/")
                        && !Part.ATTACHMENT.equalsIgnoreCase(part.getDisposition());
                content.addFile(part, name.length() > 200 ? name.substring(0, 200) : name, contentId, inline);
            } else if (type.equals("text/plain") && content.plain.length() < MAX_TEXT) {
                append(content.plain, text(part));
            } else if (type.equals("text/html") && content.html.length() < MAX_TEXT * 4) {
                append(content.html, text(part));
            }
        } catch (MessagingException | IOException | RuntimeException e) {
            // A broken part is skipped; the rest of the mail is still read
        }
    }

    private static void append(StringBuilder to, String text) {
        if (!to.isEmpty()) {
            to.append("\n\n");
        }
        to.append(text);
    }

    /** Sent by a mailer daemon or postmaster, or with the empty return path (RFC 5321) that delivery reports use. */
    static boolean fromMailSystem(MimeMessage message) {
        if (header(message, "Return-Path")
                .map(String::strip)
                .filter("<>"::equals)
                .isPresent()) {
            return true;
        }
        return first(addresses(message, "From"))
                .map(address -> address.getAddress().toLowerCase(Locale.ROOT))
                .map(address -> address.substring(0, Math.max(address.indexOf('@'), 0)))
                .filter(local -> local.equals("mailer-daemon") || local.equals("postmaster"))
                .isPresent();
    }

    private static boolean isReport(MimeMessage message) {
        try {
            ContentType type = new ContentType(message.getContentType());
            return type.match("multipart/report")
                    && "delivery-status".equalsIgnoreCase(type.getParameter("report-type"));
        } catch (MessagingException | RuntimeException e) {
            return false;
        }
    }

    private static String text(Part part) throws MessagingException, IOException {
        try {
            Object content = part.getContent();
            if (content instanceof String text) {
                return text;
            }
        } catch (UnsupportedEncodingException e) {
            // An unknown charset: read the bytes as UTF-8
        }
        return new String(bytes(part), StandardCharsets.UTF_8);
    }

    private static byte[] bytes(Part part) throws MessagingException, IOException {
        try (InputStream in = part.getInputStream()) {
            return in.readNBytes(MAX_TEXT * 4);
        }
    }

    private static String baseType(Part part) throws MessagingException {
        try {
            return new ContentType(part.getContentType()).getBaseType().toLowerCase(Locale.ROOT);
        } catch (RuntimeException | MessagingException e) {
            return "text/plain";
        }
    }

    /** The Content-ID without angle brackets. */
    private static Optional<String> contentId(Part part) {
        try {
            String[] values = part.getHeader("Content-ID");
            if (values == null || values.length == 0) {
                return Optional.empty();
            }
            String id = values[0].strip();
            if (id.startsWith("<") && id.endsWith(">")) {
                id = id.substring(1, id.length() - 1).strip();
            }
            return id.isEmpty() || id.length() > 300 ? Optional.empty() : Optional.of(id);
        } catch (MessagingException | RuntimeException e) {
            return Optional.empty();
        }
    }

    private static Optional<String> fileName(Part part) {
        try {
            return Optional.ofNullable(part.getFileName())
                    .map(MailParser::decode)
                    .map(String::strip)
                    .filter(name -> !name.isEmpty());
        } catch (MessagingException | RuntimeException e) {
            return Optional.empty();
        }
    }

    private static Optional<String> header(Message message, String name) {
        try {
            String[] values = message.getHeader(name);
            return values == null || values.length == 0 ? Optional.empty() : Optional.of(values[0]);
        } catch (MessagingException e) {
            return Optional.empty();
        }
    }

    private static List<InternetAddress> addresses(Message message, String name) {
        Optional<String> value = header(message, name);
        if (value.isEmpty()) {
            return List.of();
        }
        try {
            List<InternetAddress> list = new ArrayList<>();
            for (Address address : InternetAddress.parseHeader(value.get(), false)) {
                if (address instanceof InternetAddress internet
                        && internet.getAddress() != null
                        && internet.getAddress().contains("@")
                        && internet.getAddress().length() <= 256) {
                    list.add(internet);
                }
            }
            return list;
        } catch (AddressException e) {
            return List.of();
        }
    }

    private static List<String> emails(List<InternetAddress> addresses) {
        return addresses.stream()
                .map(address -> address.getAddress().toLowerCase(Locale.ROOT))
                .distinct()
                .limit(50)
                .toList();
    }

    private static <T> Optional<T> first(List<T> list) {
        return list.isEmpty() ? Optional.empty() : Optional.of(list.getFirst());
    }

    private static Optional<Instant> sentDate(MimeMessage message) {
        try {
            return Optional.ofNullable(message.getSentDate()).map(java.util.Date::toInstant);
        } catch (MessagingException e) {
            return Optional.empty();
        }
    }

    private static String decode(String text) {
        try {
            return MimeUtility.decodeText(MimeUtility.unfold(text));
        } catch (UnsupportedEncodingException e) {
            return text;
        }
    }

    private static FetchedMail empty(long uid) {
        return new FetchedMail(
                uid,
                true,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                List.of(),
                List.of(),
                Optional.empty(),
                "",
                List.of(),
                Optional.empty(),
                Optional.empty(),
                "",
                "",
                false,
                false,
                false,
                Optional.empty(),
                Optional.empty(),
                List.of());
    }
}
