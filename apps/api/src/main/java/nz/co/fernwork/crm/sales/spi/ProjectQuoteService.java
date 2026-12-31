package nz.co.fernwork.crm.sales.spi;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.sales.project.ProjectWorkService;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * What the invoicing module needs to make an invoice from a project (docs/adr/0009): the quotes linked to the
 * project with their lines, and who the customer is. The member must be able to open the project (access
 * scope); the quotes follow the project, so no further check is made. Plain SQL with the tenant condition.
 */
@Service
public class ProjectQuoteService {

    private final ProjectWorkService projectWorkService;
    private final JdbcClient jdbcClient;
    private final CurrentUser currentUser;

    ProjectQuoteService(ProjectWorkService projectWorkService, JdbcClient jdbcClient, CurrentUser currentUser) {
        this.projectWorkService = projectWorkService;
        this.jdbcClient = jdbcClient;
        this.currentUser = currentUser;
    }

    /** A quote of the project; amounts exclude GST unless the name says so. */
    public record ProjectQuote(
            UUID id,
            UUID customerId,
            String number,
            String title,
            String status,
            LocalDate issueDate,
            BigDecimal gstRate,
            BigDecimal subtotal,
            BigDecimal gstAmount,
            BigDecimal total,
            List<QuoteLineData> lines) {}

    public record QuoteLineData(String description, BigDecimal quantity, BigDecimal unitPrice) {}

    /** The customer's contact details for an invoice; the address is one line. */
    public record BillingContact(
            String name, Optional<String> email, Optional<String> phone, Optional<String> address) {}

    /** The quotes of the project, newest first. NOT_FOUND unless the member may open the project. */
    @Transactional(propagation = Propagation.MANDATORY)
    public List<ProjectQuote> quotesOf(UUID projectId) {
        projectWorkService.find(projectId).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        return load(projectId, Optional.empty());
    }

    /** One quote of the project, when the member may open the project. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<ProjectQuote> find(UUID projectId, UUID quoteId) {
        projectWorkService.find(projectId).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        return load(projectId, Optional.of(quoteId)).stream().findFirst();
    }

    /** The customer's name, email and phone. The caller has opened a record of this customer. */
    @Transactional(propagation = Propagation.MANDATORY)
    public BillingContact contactOf(UUID customerId) {
        UUID tenantId = currentUser.requireMember().tenantId();
        return jdbcClient
                .sql("""
                        select name, email, phone,
                               nullif(concat_ws(', ', nullif(address_line1, ''), nullif(address_line2, ''),
                                      nullif(suburb, ''), nullif(concat_ws(' ', city, postcode), '')), '')
                        from customers where tenant_id = ? and id = ? and deleted_at is null
                        """)
                .params(tenantId, customerId)
                .query((rs, row) -> new BillingContact(
                        rs.getString(1),
                        Optional.ofNullable(rs.getString(2)),
                        Optional.ofNullable(rs.getString(3)),
                        Optional.ofNullable(rs.getString(4))))
                .optional()
                .orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
    }

    private List<ProjectQuote> load(UUID projectId, Optional<UUID> quoteId) {
        UUID tenantId = currentUser.requireMember().tenantId();
        record Header(
                UUID id,
                UUID customerId,
                String number,
                String title,
                String status,
                LocalDate issueDate,
                BigDecimal gstRate,
                BigDecimal subtotal,
                BigDecimal gst,
                BigDecimal total) {}
        List<Header> headers = jdbcClient
                .sql("""
                        select id, customer_id, quote_number, title, status, issue_date, gst_rate,
                               subtotal_excl_gst, gst_amount, total_incl_gst
                        from quotes
                        where tenant_id = :tenantId and project_id = :projectId and deleted_at is null
                          and (cast(:quoteId as uuid) is null or id = :quoteId)
                        order by created_at desc, id desc
                        """)
                .param("tenantId", tenantId)
                .param("projectId", projectId)
                .param("quoteId", quoteId.orElse(null))
                .query((rs, row) -> new Header(
                        rs.getObject(1, UUID.class),
                        rs.getObject(2, UUID.class),
                        rs.getString(3),
                        rs.getString(4),
                        rs.getString(5),
                        rs.getObject(6, LocalDate.class),
                        rs.getBigDecimal(7),
                        rs.getBigDecimal(8),
                        rs.getBigDecimal(9),
                        rs.getBigDecimal(10)))
                .list();
        return headers.stream()
                .map(header -> new ProjectQuote(
                        header.id(),
                        header.customerId(),
                        header.number(),
                        header.title(),
                        header.status(),
                        header.issueDate(),
                        header.gstRate(),
                        header.subtotal(),
                        header.gst(),
                        header.total(),
                        jdbcClient
                                .sql("""
                                        select description, quantity, unit_price from quote_lines
                                        where tenant_id = ? and quote_id = ? and deleted_at is null
                                        order by line_no
                                        """)
                                .params(tenantId, header.id())
                                .query((rs, row) ->
                                        new QuoteLineData(rs.getString(1), rs.getBigDecimal(2), rs.getBigDecimal(3)))
                                .list()))
                .toList();
    }
}
