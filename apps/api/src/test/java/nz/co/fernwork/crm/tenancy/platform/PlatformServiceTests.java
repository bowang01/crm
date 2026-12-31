package nz.co.fernwork.crm.tenancy.platform;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Optional;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.junit.jupiter.api.Test;

class PlatformServiceTests {

    @Test
    void aBusinessIsInAucklandUnlessToldOtherwise() {
        assertEquals("Pacific/Auckland", PlatformService.timeZone(Optional.empty()));
        assertEquals("Pacific/Auckland", PlatformService.timeZone(Optional.of("  ")));
        assertEquals("Pacific/Chatham", PlatformService.timeZone(Optional.of(" Pacific/Chatham ")));
    }

    @Test
    void onlyRegionTimeZonesAreAccepted() {
        for (String zone : new String[] {"Mars/Olympus", "+12:00", "UTC", "Etc/GMT+12", "EST5EDT"}) {
            CrmException e = assertThrows(CrmException.class, () -> PlatformService.timeZone(Optional.of(zone)));
            assertEquals(ErrorCode.VALIDATION_FAILED, e.code());
        }
    }
}
