package nz.co.fernwork.crm.pool.meta.provider;

import java.util.Optional;

/**
 * What the webhook checks Meta's requests with (docs/adr/0013-lead-ad-intake.md): the app secret signs every delivery
 * (X-Hub-Signature-256) and the verify token answers the address check. Empty when not configured: the webhook then
 * refuses everything. On a development machine without a Meta app both are fixed local values, so a delivery can be
 * tried with curl.
 */
public record MetaWebhookSecrets(Optional<String> appSecret, Optional<String> verifyToken) {

    public static final String LOCAL_APP_SECRET = "local-meta-app-secret";
    public static final String LOCAL_VERIFY_TOKEN = "local-meta-verify-token";
}
