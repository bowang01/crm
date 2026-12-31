package nz.co.fernwork.crm.calendar.sync;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import nz.co.fernwork.crm.activities.spi.MeetingCalendarService.CalendarChange;
import nz.co.fernwork.crm.calendar.provider.CalendarClient.Attendee;
import nz.co.fernwork.crm.calendar.provider.CalendarClient.RemoteEvent;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.TextNode;

/**
 * Turns an event read back from Google into the change a meeting takes (docs/adr/0020), within the limits a
 * member's own edit has: what does not fit is cut, a duration is kept from 5 minutes to a day, the member's own
 * entry among the attendees is left out, and an all-day event keeps the meeting's time.
 */
final class RemoteChanges {

    /** The limits of a meeting's fields, as CreateMeetingRequest and Meeting check them. */
    static final int TITLE_MAX = 300;

    static final int PLACE_MAX = 500;
    static final int NOTE_MAX = 5000;
    static final int ATTENDEES_MAX = 50;
    static final int EMAIL_MAX = 254;
    static final int MIN_MINUTES = 5;
    static final int MAX_MINUTES = 24 * 60;

    /**
     * A tag of the few Google Calendar's own editor writes into a description. Only these make a description HTML:
     * a note the CRM wrote such as "Meet at &lt;Gate&gt; 3" is plain text and must come back as it went.
     */
    private static final Pattern TAG =
            Pattern.compile("<(/?)(br|b|i|u|a|p|div|span|ul|ol|li|strong|em)(\\s[^>]*)?/?>", Pattern.CASE_INSENSITIVE);

    private static final Pattern BLANK_LINES = Pattern.compile("\\n{3,}");

    private RemoteChanges() {}

    static CalendarChange toChange(RemoteEvent event) {
        if (event.cancelled()) {
            return new CalendarChange(
                    event.id(),
                    event.etag(),
                    true,
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    List.of(),
                    Optional.empty(),
                    Optional.empty(),
                    event.updated());
        }
        Optional<Instant> startsAt = Optional.empty();
        Optional<Integer> duration = Optional.empty();
        if (event.start().isPresent() && event.end().isPresent()) {
            startsAt = event.start();
            long minutes =
                    Duration.between(event.start().get(), event.end().get()).toMinutes();
            duration = Optional.of((int) Math.clamp(minutes, MIN_MINUTES, MAX_MINUTES));
        }
        return new CalendarChange(
                event.id(),
                event.etag(),
                false,
                filled(event.title()).map(title -> cut(title, TITLE_MAX)),
                startsAt,
                duration,
                filled(event.place()).map(place -> cut(place, PLACE_MAX)),
                attendees(event.attendees()),
                filled(event.description().map(RemoteChanges::plainText)).map(note -> cut(note, NOTE_MAX)),
                event.joinUrl(),
                event.updated());
    }

    /** The invited people: not the member themselves, each address once, as many as a meeting holds. */
    static List<String> attendees(List<Attendee> attendees) {
        List<String> emails = new ArrayList<>();
        for (Attendee attendee : attendees) {
            String email = attendee.email().strip();
            if (attendee.self()
                    || email.isEmpty()
                    || email.length() > EMAIL_MAX
                    || emails.stream().anyMatch(email::equalsIgnoreCase)) {
                continue;
            }
            if (emails.size() == ATTENDEES_MAX) {
                break;
            }
            emails.add(email);
        }
        return emails;
    }

    /**
     * The text of a description. Plain text, as the CRM writes it, stays as it is; HTML from Google's editor
     * becomes text with its line breaks and the entities read.
     */
    static String plainText(String description) {
        if (!TAG.matcher(description).find()) {
            return description;
        }
        Document document = Jsoup.parseBodyFragment(description);
        // wholeText() already turns <br> into a line break; blocks need one of their own
        for (Element block : document.select("p, div, li, ul, ol")) {
            block.after(new TextNode("\n"));
        }
        String text = document.body().wholeText().replace("\r", "").replace('\u00a0', ' ');
        return BLANK_LINES.matcher(text).replaceAll("\n\n").strip();
    }

    private static Optional<String> filled(Optional<String> value) {
        return value.map(String::strip).filter(text -> !text.isEmpty());
    }

    /** The text cut to the limit, without splitting a character made of two UTF-16 units (an emoji). */
    static String cut(String value, int max) {
        if (value.length() <= max) {
            return value;
        }
        int end = Character.isHighSurrogate(value.charAt(max - 1)) ? max - 1 : max;
        return value.substring(0, end);
    }
}
