package nz.co.fernwork.crm.invoicing.invoice;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import nz.co.fernwork.crm.invoicing.connection.XeroConnectionService;
import nz.co.fernwork.crm.invoicing.invoice.InvoiceFormService.Lists;
import nz.co.fernwork.crm.invoicing.invoice.dto.CreateInvoiceRequest;
import nz.co.fernwork.crm.invoicing.invoice.dto.InvoiceCountsResponse;
import nz.co.fernwork.crm.invoicing.invoice.dto.InvoiceDocumentResponse;
import nz.co.fernwork.crm.invoicing.invoice.dto.InvoiceFormResponse;
import nz.co.fernwork.crm.invoicing.invoice.dto.InvoiceListItemResponse;
import nz.co.fernwork.crm.invoicing.invoice.dto.InvoiceQuoteOptionResponse;
import nz.co.fernwork.crm.invoicing.invoice.dto.InvoiceQuoteOptionResponse.InvoiceQuoteLine;
import nz.co.fernwork.crm.invoicing.invoice.dto.InvoiceResponse;
import nz.co.fernwork.crm.invoicing.provider.XeroInvoiceDocument;
import nz.co.fernwork.crm.sales.spi.ProjectQuoteService;
import nz.co.fernwork.crm.sales.spi.ProjectQuoteService.BillingContact;
import nz.co.fernwork.crm.sales.spi.ProjectQuoteService.ProjectQuote;
import nz.co.fernwork.crm.sales.spi.WorkRecordService;
import nz.co.fernwork.crm.sales.spi.WorkRecordService.Subject;
import nz.co.fernwork.crm.sales.spi.WorkRecordService.WorkRecord;
import nz.co.fernwork.crm.settings.spi.InvoiceLetterheadService;
import nz.co.fernwork.crm.settings.spi.InvoiceTermsService;
import nz.co.fernwork.crm.shared.security.CurrentMember;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import nz.co.fernwork.crm.shared.security.Permission;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import nz.co.fernwork.crm.tenancy.spi.TenantProfileService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;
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
    private final InvoiceQueries invoiceQueries;
    private final WorkRecordService workRecordService;
    private final InvoiceAccess invoiceAccess;
    private final OwnInvoiceService ownInvoiceService;
    private final InvoiceLetterheadService invoiceLetterheadService;
    private final ProjectQuoteService projectQuoteService;
    private final XeroConnectionService xeroConnectionService;
    private final InvoiceTermsService invoiceTermsService;
    private final TenantProfileService tenantProfileService;
    private final CreateInvoiceJob createInvoiceJob;
    private final InvoiceSyncJob invoiceSyncJob;
    private final CurrentUser currentUser;
    private final JsonMapper jsonMapper;
    private final InvoiceFormService invoiceFormService;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;

    InvoiceService(
            InvoiceRepository invoiceRepository,
            InvoiceQueries invoiceQueries,
            WorkRecordService workRecordService,
            InvoiceAccess invoiceAccess,
            OwnInvoiceService ownInvoiceService,
            InvoiceLetterheadService invoiceLetterheadService,
            ProjectQuoteService projectQuoteService,
            XeroConnectionService xeroConnectionService,
            InvoiceTermsService invoiceTermsService,
            TenantProfileService tenantProfileService,
            CreateInvoiceJob createInvoiceJob,
            InvoiceSyncJob invoiceSyncJob,
            CurrentUser currentUser,
            JsonMapper jsonMapper,
            InvoiceFormService invoiceFormService,
            PlatformTransactionManager transactionManager,
            Clock clock) {
        this.invoiceRepository = invoiceRepository;
        this.invoiceQueries = invoiceQueries;
        this.workRecordService = workRecordService;
        this.invoiceAccess = invoiceAccess;
        this.ownInvoiceService = ownInvoiceService;
        this.invoiceLetterheadService = invoiceLetterheadService;
        this.projectQuoteService = projectQuoteService;
        this.xeroConnectionService = xeroConnectionService;
        this.invoiceTermsService = invoiceTermsService;
        this.tenantProfileService = tenantProfileService;
        this.createInvoiceJob = createInvoiceJob;
        this.invoiceSyncJob = invoiceSyncJob;
        this.currentUser = currentUser;
        this.jsonMapper = jsonMapper;
        this.invoiceFormService = invoiceFormService;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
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

    /** The invoices of all projects the member may open, newest first; all but the deleted ones without a status. */
    @Transactional(readOnly = true)
    public PageResponse<InvoiceListItemResponse> overview(Optional<InvoiceStatus> status, PageParams page) {
        CurrentMember member = currentUser.requireMember();
        PageResponse<InvoiceQueries.Row> rows = invoiceQueries.list(status, member.admin(), page);
        Map<UUID, String> customers = workRecordService.customerNames(rows.items().stream()
                .flatMap(row -> row.invoice().getCustomerId().stream())
                .collect(Collectors.toSet()));
        LocalDate today = today();
        return new PageResponse<>(
                rows.items().stream()
                        .map(row -> new InvoiceListItemResponse(
                                response(row.invoice(), today),
                                Optional.ofNullable(row.projectName()),
                                row.invoice()
                                        .getCustomerId()
                                        .flatMap(id -> Optional.ofNullable(customers.get(id)))
                                        .or(() -> Optional.of(contactName(row.invoice())))))
                        .toList(),
                rows.page(),
                rows.pageSize(),
                rows.total());
    }

    @Transactional(readOnly = true)
    public InvoiceCountsResponse counts() {
        Map<InvoiceStatus, Long> counts =
                invoiceQueries.counts(currentUser.requireMember().admin());
        return new InvoiceCountsResponse(
                counts.getOrDefault(InvoiceStatus.DRAFT, 0L),
                counts.getOrDefault(InvoiceStatus.SUBMITTED, 0L),
                counts.getOrDefault(InvoiceStatus.AUTHORISED, 0L));
    }

    /** The quotes of a project that an invoice can be made from. Needs the role switch. */
    @Transactional(readOnly = true)
    public PageResponse<InvoiceQuoteOptionResponse> quoteOptions(UUID projectId, PageParams page) {
        currentUser.require(Permission.CREATE_INVOICES);
        List<InvoiceQuoteOptionResponse> all = projectQuoteService.quotesOf(projectId).stream()
                .filter(quote -> !"DECLINED".equals(quote.status()))
                .map(quote -> new InvoiceQuoteOptionResponse(
                        quote.id(),
                        quote.number(),
                        quote.title(),
                        quote.status(),
                        quote.issueDate(),
                        quote.subtotal(),
                        quote.total(),
                        quote.gstRate(),
                        invoiceRepository.invoicedSubtotal(quote.id()),
                        quote.lines().stream()
                                .map(line ->
                                        new InvoiceQuoteLine(line.description(), line.quantity(), line.unitPrice()))
                                .toList()))
                .toList();
        List<InvoiceQuoteOptionResponse> items = all.stream()
                .skip((long) (page.page() - 1) * page.pageSize())
                .limit(page.pageSize())
                .toList();
        return new PageResponse<>(items, page.page(), page.pageSize(), all.size());
    }

    /** What the invoice form offers. Reads Xero, so it holds no transaction. */
    public InvoiceFormResponse form(boolean refresh) {
        CurrentMember member = currentUser.require(Permission.CREATE_INVOICES);
        if (!xeroConnectionService.newInvoicesInXero()) {
            return InvoiceDocuments.ownForm(
                    invoiceLetterheadService.current(), today(), invoiceTermsService.paymentDays(member.tenantId()));
        }
        Lists lists = invoiceFormService.lists(refresh);
        return InvoiceDocuments.form(
                lists,
                invoiceLetterheadService.current(),
                tenantProfileService.current().currency(),
                today(),
                invoiceTermsService.paymentDays(member.tenantId()));
    }

    /**
     * One whole invoice, for whoever may open its project: as Xero has it now, else what the CRM sent. Reads Xero,
     * so it holds no transaction while it does.
     */
    public InvoiceDocumentResponse document(UUID id) {
        currentUser.requireMember();
        Invoice invoice = transactionTemplate.execute(status -> invoiceAccess.open(id));
        if (invoice.own()) {
            return fromCrm(
                    invoice, Optional.empty(), transactionTemplate.execute(status -> ownInvoiceService.payments(id)));
        }
        Optional<Lists> lists =
                xeroConnectionService.ready() ? Optional.of(invoiceFormService.lists(false)) : Optional.empty();
        Optional<XeroInvoiceDocument> fromXero =
                lists.isPresent() ? invoice.xeroInvoiceId().flatMap(invoiceFormService::document) : Optional.empty();
        return fromXero.map(document -> InvoiceDocuments.fromXero(invoice, document, lists))
                .orElseGet(() -> fromCrm(invoice, lists, List.of()));
    }

    private InvoiceDocumentResponse fromCrm(Invoice invoice, Optional<Lists> lists, List<InvoicePayment> payments) {
        return InvoiceDocuments.fromCrm(
                invoice,
                List.of(jsonMapper.readValue(invoice.getLines(), InvoiceLine[].class)),
                contactName(invoice),
                tenantProfileService.current().currency(),
                lists,
                payments);
    }

    private String contactName(Invoice invoice) {
        return jsonMapper.readTree(invoice.getContact()).path("name").asString("");
    }

    /**
     * Saves the invoice and queues the job that makes it in Xero. When new invoices are not made in Xero, the CRM
     * makes the invoice itself (docs/adr/0014). It may come to more than its quote: work is often added
     * on the way, and the form warns the member. Xero's lists are read before the transaction starts.
     */
    public InvoiceResponse create(CreateInvoiceRequest request) {
        CurrentMember member = currentUser.require(Permission.CREATE_INVOICES);
        Optional<Lists> lists = xeroConnectionService.newInvoicesInXero()
                ? Optional.of(invoiceFormService.lists(false))
                : Optional.empty();
        return transactionTemplate.execute(status -> save(request, member, lists));
    }

    private InvoiceResponse save(CreateInvoiceRequest request, CurrentMember member, Optional<Lists> lists) {
        // The lock makes a repeat wait for the first request, so it finds the invoice
        WorkRecord record = workRecordService.lock(project(request.projectId()));
        Optional<Invoice> sentBefore = invoiceRepository.findByRequestId(request.requestId());
        if (sentBefore.isPresent()) {
            if (!sentBefore.get().getProjectId().equals(Optional.of(request.projectId()))) {
                throw new CrmException(ErrorCode.CONFLICT, "The request id belongs to another project");
            }
            return response(sentBefore.get(), today());
        }
        if ((request.source() == InvoiceSource.XERO) != lists.isPresent()) {
            // An admin switched while the form was open: an approved invoice must not land where nobody expects it
            throw new CrmException(ErrorCode.INVOICE_SOURCE_CHANGED);
        }
        ProjectQuote quote = projectQuoteService
                .find(request.projectId(), request.quoteId())
                .orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        if ("DECLINED".equals(quote.status())) {
            throw new CrmException(ErrorCode.CONFLICT, "A declined quote cannot be invoiced");
        }
        InvoiceContent content = lists.map(xero -> InvoiceContent.of(
                        request, xero.settings(), xero.connection().salesAccountCode(), quote.gstRate()))
                .orElseGet(() -> ownInvoiceService.content(request, quote.gstRate()));
        InvoiceAmounts amounts = InvoiceAmounts.of(content.lines(), content.taxMode());
        BillingContact contact = projectQuoteService.contactOf(record.customerId());
        Invoice made = Invoice.creating(
                request.requestId(),
                record.customerId(),
                request.projectId(),
                quote.id(),
                amounts.shareOf(quote.subtotal()),
                content,
                request.issueDate(),
                request.dueDate(),
                quote.gstRate(),
                amounts,
                jsonMapper.writeValueAsString(content.lines()),
                lists.isPresent() ? contactJson(contact) : jsonMapper.writeValueAsString(InvoiceBuyer.of(contact)),
                record.ownerId().orElse(member.userId()),
                record.teamId());
        Invoice invoice = invoiceRepository.save(lists.isPresent() ? made : made.keptInCrm());
        invoiceRepository.flush();
        if (lists.isPresent()) {
            createInvoiceJob.enqueueAfterCommit(member.tenantId(), invoice.getId());
        } else if (content.approve()) {
            ownInvoiceService.issue(invoice, member);
            invoiceRepository.flush();
        }
        return response(invoice, today());
    }

    /** Tries again to make an invoice that failed. */
    @Transactional
    public InvoiceResponse retry(UUID id) {
        CurrentMember member = currentUser.require(Permission.CREATE_INVOICES);
        Invoice found = invoiceRepository.findById(id).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        // The customer, then the project, like making an invoice; NOT_FOUND when the project cannot be opened
        workRecordService.lock(project(found.getProjectId().orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND))));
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
        CurrentMember member = currentUser.require(Permission.CREATE_INVOICES);
        invoiceSyncJob.enqueueForMember(member.tenantId());
    }

    /**
     * An admin's full resync: the next sync, queued now, follows every open invoice by id (docs/adr/0015). Needs the
     * role switch for settings.
     */
    public void fullSyncNow() {
        CurrentMember member = currentUser.require(Permission.MANAGE_SETTINGS);
        xeroConnectionService.requestFullSync();
        invoiceSyncJob.enqueueFullSync(member.tenantId());
    }

    private static Subject project(UUID projectId) {
        return new Subject(Optional.empty(), Optional.empty(), Optional.of(projectId));
    }

    private LocalDate today() {
        return LocalDate.now(
                clock.withZone(ZoneId.of(tenantProfileService.current().timeZone())));
    }

    private String contactJson(BillingContact contact) {
        ObjectNode node = jsonMapper.createObjectNode();
        node.put("name", contact.name());
        contact.email().ifPresent(email -> node.put("email", email));
        contact.phone().ifPresent(phone -> node.put("phone", phone));
        return jsonMapper.writeValueAsString(node);
    }

    static InvoiceResponse response(Invoice invoice, LocalDate today) {
        return new InvoiceResponse(
                invoice.getId(),
                invoice.getSource(),
                invoice.getSourceInvoiceId(),
                invoice.getProjectId(),
                invoice.getQuoteId(),
                invoice.getStatus(),
                invoice.getInvoiceNumber(),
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
