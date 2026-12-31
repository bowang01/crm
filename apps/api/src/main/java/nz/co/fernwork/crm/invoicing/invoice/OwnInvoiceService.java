package nz.co.fernwork.crm.invoicing.invoice;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.activities.spi.InvoiceNotificationService;
import nz.co.fernwork.crm.invoicing.invoice.dto.ChangeInvoiceStatusRequest;
import nz.co.fernwork.crm.invoicing.invoice.dto.CreateInvoiceRequest;
import nz.co.fernwork.crm.invoicing.invoice.dto.InvoiceResponse;
import nz.co.fernwork.crm.invoicing.invoice.dto.RecordInvoicePaymentRequest;
import nz.co.fernwork.crm.invoicing.invoice.dto.UpdateInvoiceRequest;
import nz.co.fernwork.crm.sales.spi.ProjectQuoteService;
import nz.co.fernwork.crm.settings.spi.InvoiceLetterheadService;
import nz.co.fernwork.crm.shared.audit.AuditLogService;
import nz.co.fernwork.crm.shared.security.CurrentMember;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import nz.co.fernwork.crm.shared.security.Permission;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import nz.co.fernwork.crm.tenancy.spi.TenantProfileService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * Invoices made in the CRM, for a business without Xero (docs/adr/0014). The same statuses and rules as in Xero,
 * but the CRM has the only original: a number is given at approval, and an issued invoice never changes.
 */
@Service
class OwnInvoiceService {

    private final InvoiceRepository invoiceRepository;
    private final InvoicePaymentRepository invoicePaymentRepository;
    private final InvoiceAccess invoiceAccess;
    private final ProjectQuoteService projectQuoteService;
    private final InvoiceLetterheadService invoiceLetterheadService;
    private final InvoicePdfWriter invoicePdfWriter;
    private final InvoiceNotificationService invoiceNotificationService;
    private final AuditLogService auditLogService;
    private final TenantProfileService tenantProfileService;
    private final CurrentUser currentUser;
    private final JsonMapper jsonMapper;
    private final Clock clock;

    OwnInvoiceService(
            InvoiceRepository invoiceRepository,
            InvoicePaymentRepository invoicePaymentRepository,
            InvoiceAccess invoiceAccess,
            ProjectQuoteService projectQuoteService,
            InvoiceLetterheadService invoiceLetterheadService,
            InvoicePdfWriter invoicePdfWriter,
            InvoiceNotificationService invoiceNotificationService,
            AuditLogService auditLogService,
            TenantProfileService tenantProfileService,
            CurrentUser currentUser,
            JsonMapper jsonMapper,
            Clock clock) {
        this.invoiceRepository = invoiceRepository;
        this.invoicePaymentRepository = invoicePaymentRepository;
        this.invoiceAccess = invoiceAccess;
        this.projectQuoteService = projectQuoteService;
        this.invoiceLetterheadService = invoiceLetterheadService;
        this.invoicePdfWriter = invoicePdfWriter;
        this.invoiceNotificationService = invoiceNotificationService;
        this.auditLogService = auditLogService;
        this.tenantProfileService = tenantProfileService;
        this.currentUser = currentUser;
        this.jsonMapper = jsonMapper;
        this.clock = clock;
    }

    /** Checks what the member filled in. A business that is not registered for GST must not charge it. */
    @Transactional(propagation = Propagation.MANDATORY)
    public InvoiceContent content(CreateInvoiceRequest request, BigDecimal quoteGstRate) {
        InvoiceContent content = InvoiceContent.of(request, Optional.empty(), "", quoteGstRate);
        if (content.taxMode() != InvoiceTaxMode.NO_TAX && !invoiceLetterheadService.gstRegistered()) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "The business is not registered for GST");
        }
        return content;
    }

    /** Approves a draft: checks what the law asks for, copies the business and the customer, and takes a number. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void issue(Invoice invoice, CurrentMember member) {
        // Locks the settings row, always the last lock; approvals of one business wait for each other here
        InvoiceIssuer issuer = InvoiceIssuer.of(invoiceLetterheadService.lockCurrent());
        InvoiceBuyer buyer = invoice.getCustomerId()
                .map(projectQuoteService::contactOf)
                .map(InvoiceBuyer::of)
                .orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        invoice.requireIssuable(issuer, buyer);
        String from = invoice.getStatus().name();
        String number =
                invoiceLetterheadService.takeNumber(taken -> invoiceRepository.existsNumber(member.tenantId(), taken));
        invoice.issue(
                number, jsonMapper.writeValueAsString(issuer), jsonMapper.writeValueAsString(buyer), clock.instant());
        auditLogService.recordInvoiceStatus(
                member.userId(), invoice.getId(), from, invoice.getStatus().name());
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public InvoiceResponse changeStatus(UUID id, ChangeInvoiceStatusRequest request) {
        CurrentMember member = currentUser.require(Permission.CREATE_INVOICES);
        Invoice invoice = invoiceAccess.lock(id);
        InvoiceStatus to = request.to();
        boolean sameTotal = invoice.getTotal().compareTo(request.totalInclGst()) == 0;
        if (invoice.getStatus() == to && sameTotal) {
            // Sent twice
            return response(invoice);
        }
        // The version too: a colleague may have changed the lines or dates, and an approved invoice stays as it is
        if (invoice.getStatus() != request.from() || !sameTotal || invoice.getVersion() != request.version()) {
            throw new CrmException(ErrorCode.INVOICE_CHANGED);
        }
        if (to == InvoiceStatus.AUTHORISED) {
            issue(invoice, member);
        } else {
            invoice.moveTo(to);
            auditLogService.recordInvoiceStatus(
                    member.userId(), id, request.from().name(), to.name());
        }
        invoiceRepository.flush();
        return response(invoice);
    }

    /** Changes a draft. An issued invoice is voided and made again instead. */
    @Transactional
    public InvoiceResponse update(UUID id, UpdateInvoiceRequest request) {
        currentUser.require(Permission.CREATE_INVOICES);
        Invoice invoice = invoiceAccess.lock(id);
        invoice.checkVersion(request.version());
        InvoiceContent content = content(
                new CreateInvoiceRequest(
                        InvoiceSource.CRM,
                        id,
                        id,
                        id,
                        request.issueDate(),
                        request.dueDate(),
                        request.reference(),
                        Optional.empty(),
                        request.taxMode(),
                        false,
                        request.lines()),
                invoice.getGstRate());
        InvoiceAmounts amounts = InvoiceAmounts.of(content.lines(), content.taxMode());
        BigDecimal share = invoice.getProjectId()
                .flatMap(projectId -> invoice.getQuoteId().flatMap(quote -> projectQuoteService.find(projectId, quote)))
                .map(quote -> amounts.shareOf(quote.subtotal()))
                .orElse(invoice.getSharePercent());
        invoice.changeDraft(
                content,
                request.issueDate(),
                request.dueDate(),
                amounts,
                share,
                jsonMapper.writeValueAsString(content.lines()));
        invoiceRepository.flush();
        return response(invoice);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public InvoiceResponse recordPayment(UUID id, RecordInvoicePaymentRequest request) {
        CurrentMember member = currentUser.require(Permission.RECORD_PAYMENTS);
        Invoice invoice = invoiceAccess.lock(id);
        Optional<InvoicePayment> sentBefore = invoicePaymentRepository.findByRequestId(request.requestId());
        if (sentBefore.isPresent()) {
            return response(invoice);
        }
        if (invoice.getStatus() != InvoiceStatus.AUTHORISED
                || invoice.getAmountDue().compareTo(request.amountDue()) != 0) {
            throw new CrmException(ErrorCode.INVOICE_CHANGED);
        }
        invoicePaymentRepository.save(InvoicePayment.of(
                id,
                request.requestId(),
                request.date(),
                request.amount(),
                request.reference().map(String::strip).filter(text -> !text.isEmpty())));
        if (invoice.receivePayment(request.amount(), clock.instant())
                && !invoice.getOwnerId().equals(member.userId())) {
            invoice.getProjectId()
                    .ifPresent(projectId -> invoiceNotificationService.invoicePaid(invoice.getOwnerId(), projectId));
        }
        auditLogService.recordInvoicePayment(member.userId(), id);
        invoiceRepository.flush();
        return response(invoice);
    }

    /** Takes back a payment recorded by mistake; a paid invoice waits for payment again. */
    @Transactional
    public InvoiceResponse removePayment(UUID id, UUID paymentId) {
        CurrentMember member = currentUser.require(Permission.RECORD_PAYMENTS);
        Invoice invoice = invoiceAccess.lock(id);
        InvoicePayment payment = invoicePaymentRepository
                .findById(paymentId)
                .filter(found -> found.getInvoiceId().equals(id))
                .orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        payment.remove(clock.instant());
        invoice.takeBackPayment(payment.getAmount());
        auditLogService.recordInvoicePaymentRemoved(member.userId(), id);
        invoiceRepository.flush();
        return response(invoice);
    }

    List<InvoicePayment> payments(UUID invoiceId) {
        return invoicePaymentRepository.findByInvoice(invoiceId);
    }

    record Pdf(String fileName, byte[] content) {}

    /** The document of an invoice made in the CRM; a draft is marked as one and shows the business as it is now. */
    @Transactional(readOnly = true)
    public Pdf pdf(UUID id) {
        currentUser.requireMember();
        Invoice invoice = invoiceAccess.open(id);
        if (!invoice.own()) {
            throw new CrmException(ErrorCode.NOT_FOUND, "The PDF of this invoice is in Xero");
        }
        return new Pdf(invoicePdfWriter.fileName(invoice), invoicePdfWriter.write(invoice));
    }

    private InvoiceResponse response(Invoice invoice) {
        return InvoiceService.response(
                invoice,
                LocalDate.now(
                        clock.withZone(ZoneId.of(tenantProfileService.current().timeZone()))));
    }
}
