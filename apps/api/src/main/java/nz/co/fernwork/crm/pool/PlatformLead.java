package nz.co.fernwork.crm.pool;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;

/**
 * A lead that an ad platform delivered (docs/adr/0013-lead-ad-intake.md), ready for the pool: trimmed, cut to the
 * lengths of pool_enquiries, with a name. The platform collected the details, so nothing is refused for its form:
 * an email that does not look like one is kept in the message, and a lead without a name is named after its email or
 * phone. Only a lead with neither an email nor a phone cannot be taken in.
 *
 * @param externalId the platform's id of the lead with a prefix, e.g. google:abc, so a lead delivered twice is stored
 *     once
 * @param detail where it came from, shown with the enquiry, e.g. "Google Ads lead form 123"
 */
public record PlatformLead(
        String externalId,
        String name,
        Optional<String> email,
        Optional<String> phone,
        Optional<String> company,
        Optional<String> message,
        String detail) {

    static final int NAME = 200;
    static final int EMAIL = 256;
    static final int PHONE = 30;
    static final int COMPANY = 200;
    static final int MESSAGE = 5000;
    static final int DETAIL = 300;
    static final int EXTERNAL_ID = 100;

    /** What a platform sent, before the rules above. Answers are other questions of the form, as "label: value". */
    public record Sent(
            String externalId,
            Optional<String> name,
            Optional<String> email,
            Optional<String> phone,
            Optional<String> company,
            List<String> answers,
            String detail) {}

    /** Empty when the lead has neither an email nor a phone. */
    public static Optional<PlatformLead> of(Sent sent) {
        List<String> lines = new ArrayList<>();
        Optional<String> email = clean(sent.email());
        if (email.isPresent() && (!looksLikeEmail(email.get()) || email.get().length() > EMAIL)) {
            lines.add("Email: " + email.get());
            email = Optional.empty();
        }
        Optional<String> phone = clean(sent.phone());
        if (phone.isPresent() && phone.get().length() > PHONE) {
            lines.add("Phone: " + phone.get());
            phone = Optional.empty();
        }
        if (email.isEmpty() && phone.isEmpty()) {
            return Optional.empty();
        }
        Optional<String> contact = email.isPresent() ? email : phone;
        String name = clean(sent.name()).or(() -> contact).orElseThrow();
        sent.answers().stream()
                .map(String::strip)
                .filter(line -> !line.isEmpty())
                .forEach(lines::add);
        Optional<String> message =
                lines.isEmpty() ? Optional.empty() : Optional.of(cut(String.join("\n", lines), MESSAGE));
        return Optional.of(new PlatformLead(
                externalId(sent.externalId().strip()),
                cut(name, NAME),
                email,
                phone,
                clean(sent.company()).map(company -> cut(company, COMPANY)),
                message,
                cut(sent.detail().strip(), DETAIL)));
    }

    /**
     * The id as it is when it fits the column; a longer one (Google's test lead id has 100 characters) becomes its
     * prefix and the SHA-256 of the whole id, e.g. google:#3f2a..., so two long ids never end up the same.
     */
    static String externalId(String id) {
        if (id.length() <= EXTERNAL_ID) {
            return id;
        }
        int colon = id.indexOf(':');
        String prefix = colon > 0 && colon < 20 ? id.substring(0, colon + 1) : "";
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(id.getBytes(StandardCharsets.UTF_8));
            return prefix + "#" + HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available");
        }
    }

    private static Optional<String> clean(Optional<String> value) {
        return value.map(String::strip).filter(text -> !text.isEmpty());
    }

    private static String cut(String text, int max) {
        return text.length() <= max ? text : text.substring(0, max);
    }

    /** The same loose check as the website form. */
    private static boolean looksLikeEmail(String value) {
        int at = value.indexOf('@');
        return at > 0
                && at == value.lastIndexOf('@')
                && value.indexOf('.', at) > at + 1
                && !value.endsWith(".")
                && value.chars().noneMatch(Character::isWhitespace);
    }
}
