package nz.co.fernwork.crm.inbox.message;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The Message-IDs a received mail names in its In-Reply-To and References headers (RFC 5322: ids in angle
 * brackets, separated by spaces, folded over lines). They are only used to find the mail's conversation.
 */
final class MailHeaders {

    /** References keeps the newest ids; a long thread names hundreds. */
    static final int MAX_REFERENCES = 20;

    static final int MAX_ID_LENGTH = 300;

    private static final Pattern ID = Pattern.compile("<[^<>\\s]{1,298}>");

    private MailHeaders() {}

    /** The first id in an In-Reply-To value, if it has one. */
    static Optional<String> inReplyTo(String value) {
        Matcher matcher = ID.matcher(value == null ? "" : value);
        return matcher.find() ? Optional.of(matcher.group()) : Optional.empty();
    }

    /** The ids of a References value, oldest first, without repeats, the newest 20 at most. */
    static List<String> references(String value) {
        Set<String> ids = new LinkedHashSet<>();
        Matcher matcher = ID.matcher(value == null ? "" : value);
        while (matcher.find()) {
            ids.add(matcher.group());
        }
        List<String> list = new ArrayList<>(ids);
        return list.subList(Math.max(0, list.size() - MAX_REFERENCES), list.size());
    }

    /** All ids a mail names, In-Reply-To first: the most likely parent is tried first. */
    static List<String> named(Optional<String> inReplyTo, List<String> references) {
        Set<String> ids = new LinkedHashSet<>();
        inReplyTo.ifPresent(ids::add);
        for (int i = references.size() - 1; i >= 0; i--) {
            ids.add(references.get(i));
        }
        return List.copyOf(ids);
    }
}
