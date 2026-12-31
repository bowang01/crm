package nz.co.fernwork.crm.invoicing.provider;

import java.util.Optional;

/**
 * The key Xero signs webhook deliveries with (docs/adr/0015), from the app's webhook settings in the Xero developer
 * console. Empty when not configured: the webhook then refuses every delivery. A development machine without a Xero
 * app gets {@link #LOCAL_KEY}, so deliveries can be tried by hand.
 */
public record XeroWebhookKey(Optional<String> key) {

    public static final String LOCAL_KEY = "local-xero-webhook-key";
}
