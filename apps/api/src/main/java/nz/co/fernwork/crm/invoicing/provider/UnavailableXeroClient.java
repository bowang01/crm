package nz.co.fernwork.crm.invoicing.provider;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;

/** Used when no Xero app is configured outside development: connecting is refused (INTEGRATION_NOT_CONFIGURED). */
public class UnavailableXeroClient implements XeroClient {

    @Override
    public boolean available() {
        return false;
    }

    @Override
    public boolean local() {
        return false;
    }

    @Override
    public String authorizationUrl(String redirectUri, String state) {
        throw notConfigured();
    }

    @Override
    public XeroTokens exchangeCode(String code, String redirectUri) {
        throw notConfigured();
    }

    @Override
    public XeroTokens refresh(String refreshToken) {
        throw notConfigured();
    }

    @Override
    public Optional<String> findContactByEmail(String accessToken, String xeroTenantId, String email) {
        throw notConfigured();
    }

    @Override
    public String createContact(
            String accessToken, String xeroTenantId, String name, Optional<String> email, Optional<String> phone) {
        throw notConfigured();
    }

    @Override
    public void changeInvoiceStatus(String accessToken, String xeroTenantId, String invoiceId, String status) {
        throw notConfigured();
    }

    @Override
    public void recordPayment(String accessToken, String xeroTenantId, PaymentDraft payment, String idempotencyKey) {
        throw notConfigured();
    }

    @Override
    public XeroInvoiceSettings getInvoiceSettings(String accessToken, String xeroTenantId) {
        throw notConfigured();
    }

    @Override
    public Optional<XeroInvoiceDocument> getInvoice(String accessToken, String xeroTenantId, String invoiceId) {
        throw notConfigured();
    }

    @Override
    public XeroInvoice createInvoice(
            String accessToken, String xeroTenantId, InvoiceDraft draft, String idempotencyKey) {
        throw notConfigured();
    }

    @Override
    public List<XeroInvoice> getInvoices(String accessToken, String xeroTenantId, List<String> invoiceIds) {
        throw notConfigured();
    }

    @Override
    public ChangedInvoices getChangedInvoices(String accessToken, String xeroTenantId, Instant since, int page) {
        throw notConfigured();
    }

    private static CrmException notConfigured() {
        return new CrmException(ErrorCode.INTEGRATION_NOT_CONFIGURED);
    }
}
