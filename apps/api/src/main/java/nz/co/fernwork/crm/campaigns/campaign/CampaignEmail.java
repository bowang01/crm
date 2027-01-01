package nz.co.fernwork.crm.campaigns.campaign;

import java.net.URI;
import java.util.UUID;
import nz.co.fernwork.crm.messaging.spi.BroadcastEmailSender;
import nz.co.fernwork.crm.settings.spi.CampaignBrandingService.Branding;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import nz.co.fernwork.crm.tenancy.spi.DemoTenantService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
class CampaignEmail {
    private final BroadcastEmailSender broadcastEmailSender;
    private final DemoTenantService demoTenantService;
    private final String publicBaseUrl;

    CampaignEmail(
            BroadcastEmailSender broadcastEmailSender,
            DemoTenantService demoTenantService,
            @Value("${crm.public-base-url:}") String publicBaseUrl) {
        this.broadcastEmailSender = broadcastEmailSender;
        this.demoTenantService = demoTenantService;
        this.publicBaseUrl = publicBaseUrl.replaceAll("/+$", "");
    }

    void checkReady(Campaign campaign, Branding branding) {
        if (branding.contact().isBlank()) {
            throw new CrmException(ErrorCode.CAMPAIGN_CONTACT_REQUIRED);
        }
        // The demo business sends nothing (docs/adr/0024), so it needs no provider
        if (demoTenantService.isDemo(campaign.getTenantId())) {
            return;
        }
        if (!broadcastEmailSender.ready() || (!broadcastEmailSender.local() && !hasSecurePublicUrl())) {
            throw new CrmException(ErrorCode.CAMPAIGN_SENDER_UNAVAILABLE);
        }
    }

    private boolean hasSecurePublicUrl() {
        try {
            URI uri = URI.create(publicBaseUrl);
            return "https".equalsIgnoreCase(uri.getScheme())
                    && uri.getHost() != null
                    && uri.getRawQuery() == null
                    && uri.getRawFragment() == null
                    && uri.getUserInfo() == null;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    String send(Campaign campaign, CampaignRecipient recipient, Branding branding, String name, String replyTo) {
        if (demoTenantService.isDemo(campaign.getTenantId())) {
            // Marked sent, never handed to the provider (docs/adr/0024)
            return "demo-" + UUID.randomUUID();
        }
        String base = publicBaseUrl.isBlank() ? "http://localhost:8082" : publicBaseUrl;
        String unsubscribe = base + "/unsubscribe#token=" + recipient.token();
        String oneClick = base + "/api/v1/public/unsubscribe/one-click?token=" + recipient.token();
        String subject =
                fill(campaign.subject().orElseThrow(), name, branding.name()).replaceAll("[\\r\\n]", " ");
        String body = fill(campaign.body().orElseThrow(), name, branding.name()) + "\n\n" + branding.name() + "\n"
                + branding.contact() + "\n\nUnsubscribe: " + unsubscribe;
        return broadcastEmailSender.send(new BroadcastEmailSender.Email(
                recipient.getId(), branding.name(), recipient.address(), replyTo, subject, body, oneClick));
    }

    static String fill(String template, String name, String business) {
        return java.util.regex.Pattern.compile("\\{name}|\\{business}")
                .matcher(template)
                .replaceAll(match ->
                        java.util.regex.Matcher.quoteReplacement(match.group().equals("{name}") ? name : business));
    }
}
