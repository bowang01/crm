package nz.co.fernwork.crm.delivery.checklist;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.junit.jupiter.api.Test;

class ProjectChecklistTests {

    private static final Instant NOW = Instant.parse("2026-12-22T01:00:00Z");
    private static final UUID MEMBER = UUID.randomUUID();

    private static ProjectChecklist checklist() {
        return ProjectChecklist.start(UUID.randomUUID(), NOW);
    }

    @Test
    void signingNeedsEveryCheckTicked() {
        ProjectChecklist checklist = checklist();

        CrmException e = assertThrows(
                CrmException.class, () -> checklist.sign(false, "Aroha Smith", MEMBER, UUID.randomUUID(), NOW));

        assertEquals(ErrorCode.CONFLICT, e.code());
        assertFalse(checklist.isSigned());
    }

    @Test
    void aSignedChecklistRecordsWhoSignedAndWhoCollectedIt() {
        ProjectChecklist checklist = checklist();
        UUID file = UUID.randomUUID();

        checklist.sign(true, "Aroha Smith", MEMBER, file, NOW);

        assertTrue(checklist.isSigned());
        assertEquals(Optional.of("Aroha Smith"), checklist.getSignerName());
        assertEquals(Optional.of(MEMBER), checklist.getSignedById());
        assertEquals(Optional.of(file), checklist.getSignatureAttachmentId());
    }

    @Test
    void aSignedChecklistCannotBeSavedOrSignedAgain() {
        ProjectChecklist checklist = checklist();
        checklist.sign(true, "Aroha", MEMBER, UUID.randomUUID(), NOW);

        assertEquals(
                ErrorCode.CONFLICT,
                assertThrows(CrmException.class, () -> checklist.itemsSaved(NOW.plusSeconds(1)))
                        .code());
        assertEquals(
                ErrorCode.CONFLICT,
                assertThrows(CrmException.class, () -> checklist.sign(true, "Other", MEMBER, UUID.randomUUID(), NOW))
                        .code());
    }

    @Test
    void theNameOfThePersonSigningIsNeeded() {
        ProjectChecklist checklist = checklist();

        assertThrows(CrmException.class, () -> checklist.sign(true, "  ", MEMBER, UUID.randomUUID(), NOW));
        assertFalse(checklist.isSigned());
    }

    @Test
    void onlyWhoCollectedTheSignatureOrAnAdminOpensItAgain() {
        ProjectChecklist checklist = checklist();
        UUID file = UUID.randomUUID();
        checklist.sign(true, "Aroha", MEMBER, file, NOW);

        CrmException other = assertThrows(CrmException.class, () -> checklist.reopen(UUID.randomUUID(), false));
        UUID returned = checklist.reopen(UUID.randomUUID(), true);

        assertEquals(ErrorCode.FORBIDDEN, other.code());
        assertEquals(file, returned);
        assertFalse(checklist.isSigned());
        assertTrue(checklist.getSignerName().isEmpty());
        checklist.itemsSaved(NOW.plusSeconds(5));
    }

    @Test
    void anUnsignedChecklistCannotBeOpened() {
        assertEquals(
                ErrorCode.CONFLICT,
                assertThrows(CrmException.class, () -> checklist().reopen(MEMBER, true))
                        .code());
    }

    @Test
    void theSignatureMustBeARealPngOfLimitedSize() {
        byte[] png = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3};
        String ok = Base64.getEncoder().encodeToString(png);

        assertEquals(png.length, SignaturePng.decode(ok).length);
        assertThrows(CrmException.class, () -> SignaturePng.decode("not base64 !!"));
        assertThrows(
                CrmException.class,
                () -> SignaturePng.decode(Base64.getEncoder().encodeToString(new byte[] {1, 2, 3, 4, 5, 6, 7, 8, 9})));
        byte[] big = new byte[SignaturePng.MAX_BYTES + 1];
        System.arraycopy(png, 0, big, 0, png.length);
        assertThrows(
                CrmException.class,
                () -> SignaturePng.decode(Base64.getEncoder().encodeToString(big)));
    }
}
