package nz.co.fernwork.crm.settings.spi;

import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** The payment terms of the business that invoices are made with (docs/adr/0009). Plain SQL with the tenant condition. */
@Service
public class InvoiceTermsService {

    private final JdbcClient jdbcClient;

    InvoiceTermsService(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    /** Days from the invoice date to the due date; 20 when the business has no settings row yet. */
    public int paymentDays(UUID tenantId) {
        return jdbcClient
                .sql("select payment_days from tenant_settings where tenant_id = ? and deleted_at is null")
                .params(tenantId)
                .query(Integer.class)
                .optional()
                .orElse(20);
    }
}
