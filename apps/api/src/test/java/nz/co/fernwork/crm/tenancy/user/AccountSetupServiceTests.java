package nz.co.fernwork.crm.tenancy.user;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.junit.jupiter.api.Test;

class AccountSetupServiceTests {

    @Test
    void aPasswordNeedsTwelveCharacters() {
        assertRejected("eleven-char");
        assertDoesNotThrow(() -> AccountSetupService.checkPassword("twelve-chars"));
    }

    @Test
    void spacesAloneAreNoPassword() {
        assertRejected(" ".repeat(12));
    }

    @Test
    void aPasswordFitsInWhatBcryptReads() {
        // 25 characters of 3 bytes each: 75 bytes, past bcrypt's 72
        assertRejected("密".repeat(25));
        assertDoesNotThrow(() -> AccountSetupService.checkPassword("密".repeat(24)));
    }

    private static void assertRejected(String password) {
        CrmException e = assertThrows(CrmException.class, () -> AccountSetupService.checkPassword(password));
        assertEquals(ErrorCode.VALIDATION_FAILED, e.code());
    }
}
