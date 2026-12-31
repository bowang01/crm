package nz.co.fernwork.crm.sales.spi;

import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.sales.quote.QuoteService;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * What the messaging module needs to email a quote (docs/adr/0007-email-sms-and-inbox.md): which record the
 * quote belongs to, once the member may see it, and its PDF for the background job that sends it.
 */
@Service
public class QuoteDocumentService {

    private final QuoteService quoteService;
    private final JdbcClient jdbcClient;

    QuoteDocumentService(QuoteService quoteService, JdbcClient jdbcClient) {
        this.quoteService = quoteService;
        this.jdbcClient = jdbcClient;
    }

    /** A quote and the customer, lead and project it belongs to. */
    public record QuoteLinks(
            UUID id, String number, UUID customerId, Optional<UUID> leadId, Optional<UUID> projectId) {}

    /** The quote when the member may see it; NOT_FOUND otherwise. */
    @Transactional(propagation = Propagation.MANDATORY)
    public QuoteLinks find(UUID tenantId, UUID quoteId) {
        // Throws NOT_FOUND unless the member may see the quote
        String number = quoteService.get(quoteId).number();
        return jdbcClient
                .sql("select customer_id, lead_id, project_id from quotes where tenant_id = ? and id = ?")
                .params(tenantId, quoteId)
                .query((rs, row) -> new QuoteLinks(
                        quoteId,
                        number,
                        rs.getObject(1, UUID.class),
                        Optional.ofNullable(rs.getObject(2, UUID.class)),
                        Optional.ofNullable(rs.getObject(3, UUID.class))))
                .single();
    }

    /** A quote PDF with the number its file is named after. */
    public record QuoteFile(String number, byte[] content) {}

    /** The PDF for a background job: no member, the tenant condition only. Empty when the quote is gone. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<QuoteFile> render(UUID tenantId, UUID quoteId) {
        return quoteService.pdfForSending(tenantId, quoteId).map(pdf -> new QuoteFile(pdf.number(), pdf.content()));
    }
}
