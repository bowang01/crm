package nz.co.fernwork.crm.tenancy.spi;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import java.util.function.BiConsumer;

/**
 * What the demo listeners share while the demo business is made again (docs/adr/0024): the day it is made for, the
 * business's time zone, a random source with a fixed seed (the same records every day, only the dates move) and the
 * ids the listeners made, by kind, so a later module can attach its records to them.
 */
public final class DemoData {

    /** The members, by what they do. */
    public static final String ADMIN = "member.admin";

    public static final String MANAGER = "member.manager";
    public static final String SALES_REP = "member.salesRep";
    /** Every member who owns work: the managers and sales reps. */
    public static final String WORKER = "member.worker";

    /** Lead sources and enquiry types by name, put in by settings: "source.Website", "enquiryType.Repair". */
    public static final String SOURCE = "source.";

    /** Every active lead source. */
    public static final String SOURCES = "sources";

    public static final String ENQUIRY_TYPE = "enquiryType.";

    public static final String CUSTOMER = "customer";
    public static final String OPEN_LEAD = "lead.open";
    /** Won projects, and at the same index the accepted quote each was won with. */
    public static final String WON_PROJECT = "project.won";

    public static final String WON_QUOTE = "quote.won";

    private static final long SEED = 20_270_101L;

    private final UUID tenantId;
    private final LocalDate today;
    private final ZoneId zone;
    private final Random random = new Random(SEED);
    private final Map<String, List<UUID>> ids = new HashMap<>();
    private final Map<UUID, UUID> owners = new HashMap<>();
    private final Map<UUID, Contact> contacts = new HashMap<>();
    private final BiConsumer<UUID, Runnable> acting;

    /** acting runs work as another demo member and then goes back to the Admin; tenancy supplies it. */
    public DemoData(UUID tenantId, LocalDate today, ZoneId zone, BiConsumer<UUID, Runnable> acting) {
        this.tenantId = tenantId;
        this.today = today;
        this.zone = zone;
        this.acting = acting;
    }

    /**
     * Runs work as this member, for records that belong to whoever makes them (meetings, activities), so each member
     * finds their own. The member's scope applies.
     */
    public void as(UUID memberId, Runnable work) {
        acting.accept(memberId, work);
    }

    public UUID tenantId() {
        return tenantId;
    }

    public LocalDate today() {
        return today;
    }

    public ZoneId zone() {
        return zone;
    }

    public Random random() {
        return random;
    }

    /** A day before (negative) or after today. */
    public LocalDate day(int fromToday) {
        return today.plusDays(fromToday);
    }

    /** A time on a day before or after today, in the business's time zone. */
    public Instant at(int fromToday, int hour, int minute) {
        return day(fromToday).atTime(LocalTime.of(hour, minute)).atZone(zone).toInstant();
    }

    /** Records an id of this kind; owner is the member who owns the record, when it has one. */
    public void add(String kind, UUID id) {
        ids.computeIfAbsent(kind, key -> new ArrayList<>()).add(id);
    }

    public void add(String kind, UUID id, UUID owner) {
        add(kind, id);
        owners.put(id, owner);
    }

    /** The ids of this kind, in the order they were added; empty when there are none. */
    public List<UUID> ids(String kind) {
        return List.copyOf(ids.getOrDefault(kind, List.of()));
    }

    /** The only or first id of this kind; IllegalStateException when an earlier listener made none. */
    public UUID id(String kind) {
        List<UUID> found = ids(kind);
        if (found.isEmpty()) {
            throw new IllegalStateException("No demo record of kind " + kind);
        }
        return found.getFirst();
    }

    /** The owner recorded with this id; the admin when none was. */
    public UUID ownerOf(UUID recordId) {
        return owners.getOrDefault(recordId, id(ADMIN));
    }

    /** Who to write to about a record: the person, their email and what the work is (empty for a customer). */
    public record Contact(String name, String email, String work) {}

    /** Records who the person behind a customer, lead or project is, for the modules that write to them. */
    public void contact(UUID recordId, Contact contact) {
        contacts.put(recordId, contact);
    }

    /** The person recorded for this customer, lead or project. */
    public Optional<Contact> contactOf(UUID recordId) {
        return Optional.ofNullable(contacts.get(recordId));
    }

    /** One of the values, chosen with the fixed seed. */
    public <T> T pick(List<T> values) {
        return values.get(random.nextInt(values.size()));
    }
}
