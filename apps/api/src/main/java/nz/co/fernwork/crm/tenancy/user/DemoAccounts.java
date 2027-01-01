package nz.co.fernwork.crm.tenancy.user;

import java.util.Locale;

/**
 * The members of the demo business have emails under demo.example.com (docs/adr/0024). Anybody may sign in as them
 * without a password, so they must never become members of another business, and no email is sent to them.
 */
public final class DemoAccounts {

    public static final String DOMAIN = "demo.example.com";

    private DemoAccounts() {}

    /** Whether the email (case and surrounding spaces ignored) belongs to a member of the demo business. */
    public static boolean isDemoEmail(String email) {
        return email.strip().toLowerCase(Locale.ROOT).endsWith("@" + DOMAIN);
    }
}
