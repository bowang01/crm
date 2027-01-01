package nz.co.fernwork.crm.tenancy.auth;

import java.util.List;
import java.util.regex.Pattern;

/**
 * The requests the demo business refuses (docs/adr/0024): uploading files, importing, connecting integrations or the
 * mailbox, changing members, roles or teams, and purging a person. Reading is always allowed. Everything else a
 * visitor may change, because the demo data is made again every night; what it sends is never delivered
 * (DemoTenantService).
 */
final class DemoRestrictions {

    private static final String ID = "[^/]+";

    private static final List<Pattern> REFUSED = List.of(
            // Files on records, email attachments, signature pictures and the CSV import
            Pattern.compile("/api/v1/attachments"),
            Pattern.compile("/api/v1/attachments/" + ID + "/replace"),
            Pattern.compile("/api/v1/messages/attachments"),
            Pattern.compile("/api/v1/me/signature/images"),
            // The customer's signature on a checklist is a picture stored as a file
            Pattern.compile("/api/v1/projects/" + ID + "/checklist/sign"),
            Pattern.compile("/api/v1/imports(/.*)?"),
            // Calendar, Xero, Meta and the business mailbox
            Pattern.compile("/api/v1/integrations(/.*)?"),
            Pattern.compile("/api/v1/inbox/mailbox(/.*)?"),
            // Members, invitations, roles and teams: a visitor must not lock the next one out
            Pattern.compile("/api/v1/members/.*"),
            Pattern.compile("/api/v1/roles(/.*)?"),
            Pattern.compile("/api/v1/teams(/.*)?"),
            Pattern.compile("/api/v1/privacy-requests/" + ID + "/purge"));

    private DemoRestrictions() {}

    /** Whether the demo business refuses this request; the path is without the context path. */
    static boolean refuses(String method, String path) {
        if (method.equals("GET") || method.equals("HEAD") || method.equals("OPTIONS")) {
            return false;
        }
        return REFUSED.stream().anyMatch(pattern -> pattern.matcher(path).matches());
    }
}
