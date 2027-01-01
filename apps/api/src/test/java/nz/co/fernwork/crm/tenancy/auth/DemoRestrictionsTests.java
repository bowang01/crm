package nz.co.fernwork.crm.tenancy.auth;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class DemoRestrictionsTests {

    @ParameterizedTest
    @CsvSource({
        "POST, /api/v1/attachments",
        "POST, /api/v1/attachments/0190a1b2-0000-7000-8000-000000000001/replace",
        "POST, /api/v1/messages/attachments",
        "POST, /api/v1/me/signature/images",
        "POST, /api/v1/projects/0190a1b2-0000-7000-8000-000000000001/checklist/sign",
        "POST, /api/v1/imports/customers",
        "POST, /api/v1/integrations/calendar/connect",
        "POST, /api/v1/integrations/xero/connect",
        "DELETE, /api/v1/integrations/meta",
        "PUT, /api/v1/inbox/mailbox",
        "POST, /api/v1/members/invitations",
        "POST, /api/v1/members/0190a1b2-0000-7000-8000-000000000001/deactivate",
        "PUT, /api/v1/members/0190a1b2-0000-7000-8000-000000000001/role",
        "POST, /api/v1/roles",
        "PUT, /api/v1/teams/0190a1b2-0000-7000-8000-000000000001",
        "POST, /api/v1/privacy-requests/0190a1b2-0000-7000-8000-000000000001/purge"
    })
    void uploadsIntegrationsMemberChangesAndPurgesAreRefused(String method, String path) {
        assertTrue(DemoRestrictions.refuses(method, path));
    }

    @ParameterizedTest
    @CsvSource({
        "GET, /api/v1/attachments/0190a1b2-0000-7000-8000-000000000001",
        "GET, /api/v1/members",
        "GET, /api/v1/integrations/xero",
        "DELETE, /api/v1/attachments/0190a1b2-0000-7000-8000-000000000001",
        "POST, /api/v1/customers",
        "POST, /api/v1/leads",
        "POST, /api/v1/messages",
        "POST, /api/v1/campaigns",
        "PUT, /api/v1/tenant-settings/profile",
        "PUT, /api/v1/projects/0190a1b2-0000-7000-8000-000000000001/checklist",
        "POST, /api/v1/privacy-requests",
        "POST, /api/v1/attachmentsx"
    })
    void readingAndOrdinaryWorkStayOpen(String method, String path) {
        assertFalse(DemoRestrictions.refuses(method, path));
    }
}
