package nz.co.fernwork.crm.tenancy.user;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class DemoAccountsTests {

    @Test
    void knowsTheEmailsOfTheDemoMembersWhateverTheCase() {
        assertTrue(DemoAccounts.isDemoEmail("aroha.bennett@demo.example.com"));
        assertTrue(DemoAccounts.isDemoEmail(" Aroha.Bennett@DEMO.Example.com "));
    }

    @Test
    void otherEmailsAreNoDemoMembers() {
        assertFalse(DemoAccounts.isDemoEmail("aroha@example.com"));
        assertFalse(DemoAccounts.isDemoEmail("aroha@notdemo.example.com"));
        assertFalse(DemoAccounts.isDemoEmail("aroha@demo.example.com.nz"));
    }
}
