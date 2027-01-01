package nz.co.fernwork.crm.tenancy.spi;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class DemoDataTests {

    private static final ZoneId AUCKLAND = ZoneId.of("Pacific/Auckland");

    private static DemoData data() {
        return new DemoData(UUID.randomUUID(), LocalDate.of(2027, 1, 1), AUCKLAND, (member, work) -> work.run());
    }

    @Test
    void timesAreInTheBusinessTimeZone() {
        // 9:00 in Auckland on 2 January is 20:00 UTC on 1 January (daylight saving, UTC+13)
        assertEquals(Instant.parse("2027-01-01T20:00:00Z"), data().at(1, 9, 0));
        assertEquals(LocalDate.of(2026, 12, 29), data().day(-3));
    }

    @Test
    void keepsTheIdsOfEachKindInOrderWithTheirOwner() {
        DemoData data = data();
        UUID admin = UUID.randomUUID();
        UUID owner = UUID.randomUUID();
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        data.add(DemoData.ADMIN, admin);
        data.add(DemoData.CUSTOMER, first, owner);
        data.add(DemoData.CUSTOMER, second);

        assertEquals(List.of(first, second), data.ids(DemoData.CUSTOMER));
        assertEquals(owner, data.ownerOf(first));
        // Without a recorded owner, a record is the admin's
        assertEquals(admin, data.ownerOf(second));
        assertTrue(data.ids(DemoData.WON_PROJECT).isEmpty());
        assertThrows(IllegalStateException.class, () -> data.id(DemoData.WON_PROJECT));
    }

    @Test
    void makesTheSameChoicesEveryDay() {
        List<String> values = List.of("a", "b", "c", "d", "e");
        DemoData monday = data();
        DemoData tuesday = new DemoData(UUID.randomUUID(), LocalDate.of(2027, 1, 2), AUCKLAND, (m, w) -> w.run());

        for (int i = 0; i < 10; i++) {
            assertEquals(monday.pick(values), tuesday.pick(values));
        }
    }
}
