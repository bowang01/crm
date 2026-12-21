package nz.co.fernwork.crm.invoicing.invoice;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.invoicing.connection.XeroConnectionService;
import nz.co.fernwork.crm.invoicing.invoice.InvoiceAmounts.InvoiceLine;
import nz.co.fernwork.crm.invoicing.invoice.dto.CreateInvoiceRequest;
import nz.co.fernwork.crm.invoicing.invoice.dto.InvoiceQuoteOptionResponse;
import nz.co.fernwork.crm.invoicing.invoice.dto.InvoiceResponse;
import nz.co.fernwork.crm.sales.spi.ProjectQuoteService;
import nz.co.fernwork.crm.sales.spi.ProjectQuoteService.BillingContact;
import nz.co.fernwork.crm.sales.spi.ProjectQuoteService.ProjectQuote;
import nz.co.fernwork.crm.sales.spi.WorkRecordService;
import nz.co.fernwork.crm.sales.spi.WorkRecordService.Subject;
import nz.co.fernwork.crm.sales.spi.WorkRecordService.WorkRecord;
import nz.co.fernwork.crm.settings.spi.InvoiceTermsService;
import nz.co.fernwork.crm.shared.security.CurrentMember;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import nz.co.fernwork.crm.tenancy.spi.TenantProfileService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Makes invoices in Xero from projects and lists them (docs/adr/0009). Invoices follow their project for
 * access: whoever may open the project sees them; making one, or trying again, needs the role switch "create
 * invoices". Making one locks the customer, then the project (docs/architecture.md, "Records of one
 * customer"), saves the invoice as CREATING and queues the job after the commit.
 */
@Service
public class InvoiceService {

    private final InvoiceRepository invoiceRepository;
    private final WorkRecordService workRecordService;
    private final ProjectQuoteService projectQuoteService;
    private final XeroConnectionService xeroConnectionService;
    private final InvoiceTermsService invoiceTermsService;
    private final TenantProfileService tenantProfileService;
    private final CreateInvoiceJob createInvoiceJob;
    private final InvoiceSyncJob invoiceSyncJob;
    private final CurrentUser currentUser;
    private final JsonMapper jsonMapper;
    private final Clock clock;

    InvoiceService(
            InvoiceRepository invoiceRepository,
            WorkRecordService workRecordService,
            ProjectQuoteService projectQuoteService,
            XeroConnectionService xeroConnectionService,
            InvoiceTermsService invoiceTermsService,
            TenantProfileService tenantProfileService,
            CreateInvoiceJob createInvoiceJob,
            InvoiceSyncJob invoiceSyncJob,
            CurrentUser currentUser,
            JsonMapper jsonMapper,
            Clock clock) {
        this.invoiceRepository = invoiceRepository;
        this.workRecordService = workRecordService;
        this.projectQuoteService = projectQuoteService;
        this.xeroConnectionService = xeroConnectionService;
        this.invoiceTermsService = invoiceTermsService;
        this.tenantProfileService = tenantProfileService;
        this.createInvoiceJob = createInvoiceJob;
        this.invoiceSyncJob = invoiceSyncJob;
        this.currentUser = currentUser;
        this.jsonMapper = jsonMapper;
        this.clock = clock;
    }

    /** The invoices of a project the member may open, newest first. */
    @Transactional(readOnly = true)
    public PageResponse<InvoiceResponse> list(UUID projectId, PageParams page) {
        currentUser.requireMember();
        workRecordService.open(project(projectId));
        LocalDate today = today();
        List<Invoice> all = invoiceRepository.findByProject(projectId);
        List<InvoiceResponse> items = all.stream()
                .skip((long) (page.page() - 1) * page.pageSize())
                .limit(page.pageSize())
                .map(invoice -> response(invoice, today))
                .toList();
        return new PageResponse<>(items, page.page(), page.pageSize(), all.size());
    }

    /** The quotes of a project that an invoice can be made from. Needs the role switch. */
    @Transactional(readOnly = true)
    public PageResponse<InvoiceQuoteOptionResponse> quoteOptions(UUID projectId, PageParams page) {
        currentUser.requireInvoiceMaker();
        List<InvoiceQuoteOptionResponse> all = projectQuoteService.quotesOf(projectId).stream()
                .filter(quote -> !"DECLINED".equals(quote.status()))
                .map(quote -> new InvoiceQuoteOptionResponse(
                        quote.id(),
                        quote.number(),
                        quote.title(),
                        quote.status(),
                        quote.issueDate(),
                        quote.subtotal(),
                        quote.total()))
                .toList();
        List<InvoiceQuoteOptionResponse> items = all.stream()
                .skip((long) (page.page() - 1) * page.pageSize())
                .limit(page.pageSize())
                .toList();
        return new PageResponse<>(items, page.page(), page.pageSize(), all.size());
    }

    @Transactional
    public InvoiceResponse create(CreateInvoiceRequest request) {
        CurrentMember member = currentUser.requireInvoiceMaker();
        if (!xeroConnectionService.ready()) {
            throw new CrmException(ErrorCode.XERO_NOT_CONNECTED);
        }
        WorkRecord record = workRecordService.lock(project(request.projectId()));
        ProjectQuote quote = projectQuoteService
                .find(request.projectId(), request.quoteId())
                .orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        if ("DECLINED".equals(quote.status())) {
            throw new CrmException(ErrorCode.CONFLICT, "A declined quote cannot be invoiced");
        }
        if (invoiceRepository
                        .invoicedShare(quote.id())
                        .add(request.sharePercent())
                        .compareTo(new java.math.BigDecimal("100"))
                > 0) {
            throw new CrmException(ErrorCode.CONFLICT, "The quote is already invoiced for that share");
        }
        BillingContact contact = projectQuoteService.contactOf(record.customerId());
        LocalDate today = today();
        InvoiceAmounts amounts = InvoiceAmounts.of(
                quote.subtotal(),
                quote.gstAmount(),
                quote.total(),
                quote.gstRate(),
                quote.lines().stream()
                        .map(line -> new InvoiceLine(line.description(), line.quantity(), line.unitPrice()))
                        .toList(),
                request.sharePercent(),
                quote.number(),
                quote.title());
        Invoice invoice = invoiceRepository.save(Invoice.creating(
                record.customerId(),
                request.projectId(),
                quote.id(),
                request.sharePercent(),
                today,
                today.plusDays(invoiceTermsService.paymentDays(member.tenantId())),
                quote.gstRate(),
                amounts,
                linesJson(amounts),
                contactJson(contact),
                record.ownerId().orElse(member.userId()),
                record.teamId()));
        invoiceRepository.flush();
        createInvoiceJob.enqueueAfterCommit(member.tenantId(), invoice.getId());
        return response(invoice, today);
    }

    /** Tries again to make an invoice that failed. */
    @Transactional
    public InvoiceResponse retry(UUID id) {
        CurrentMember member = currentUser.requireInvoiceMaker();
        Invoice found = invoiceRepository.findById(id).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        // The customer, then the project, like making an invoice; NOT_FOUND when the project cannot be opened
        workRecordService.lock(project(found.getProjectId()));
        Invoice invoice = invoiceRepository.findById(id).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        if (!xeroConnectionService.ready()) {
            throw new CrmException(ErrorCode.XERO_NOT_CONNECTED);
        }
        invoice.retry();
        invoiceRepository.flush();
        createInvoiceJob.enqueueAfterCommit(member.tenantId(), invoice.getId());
        return response(invoice, today());
    }

    /** Asks Xero about the open invoices of the business now, instead of at the next hour. */
    public void syncNow() {
        CurrentMember member = currentUser.requireInvoiceMaker();
        invoiceSyncJob.enqueue(member.tenantId());
    }

    private static Subject project(UUID projectId) {
        return new Subject(Optional.empty(), Optional.empty(), Optional.of(projectId));
    }

    private LocalDate today() {
        return LocalDate.now(
                clock.withZone(ZoneId.of(tenantProfileService.current().timeZone())));
    }

    private String linesJson(InvoiceAmounts amounts) {
        ArrayNode lines = jsonMapper.createArrayNode();
        for (InvoiceLine line : amounts.lines()) {
            ObjectNode node = lines.addObject();
            node.put("description", line.description());
            node.put("quantity", line.quantity().toPlainString());
            node.put("unitPrice", line.unitPrice().toPlainString());
        }
        return jsonMapper.writeValueAsString(lines);
    }

    private String contactJson(BillingContact contact) {
        ObjectNode node = jsonMapper.createObjectNode();
        node.put("name", contact.name());
        contact.email().ifPresent(email -> node.put("email", email));
        contact.phone().ifPresent(phone -> node.put("phone", phone));
        return jsonMapper.writeValueAsString(node);
    }

    private static InvoiceResponse response(Invoice invoice, LocalDate today) {
        return new InvoiceResponse(
                invoice.getId(),
                invoice.getProjectId(),
                invoice.getQuoteId(),
                invoice.getStatus(),
                invoice.getInvoiceNumber(),
                invoice.getXeroInvoiceId(),
                invoice.getSharePercent(),
                invoice.getIssueDate(),
                invoice.getDueDate(),
                invoice.getSubtotal(),
                invoice.getGst(),
                invoice.getTotal(),
                invoice.getAmountDue(),
                invoice.getAmountPaid(),
                invoice.overdue(today),
                invoice.getErrorCode(),
                invoice.getLastSyncedAt(),
                invoice.getCreatedAt(),
                invoice.getVersion());
    }
}
