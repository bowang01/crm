package nz.co.fernwork.crm.invoicing.invoice;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.invoicing.invoice.dto.ChangeInvoiceStatusRequest;
import nz.co.fernwork.crm.invoicing.invoice.dto.CreateInvoiceRequest;
import nz.co.fernwork.crm.invoicing.invoice.dto.InvoiceCountsResponse;
import nz.co.fernwork.crm.invoicing.invoice.dto.InvoiceDocumentResponse;
import nz.co.fernwork.crm.invoicing.invoice.dto.InvoiceFormResponse;
import nz.co.fernwork.crm.invoicing.invoice.dto.InvoiceListItemResponse;
import nz.co.fernwork.crm.invoicing.invoice.dto.InvoicePaymentFormResponse;
import nz.co.fernwork.crm.invoicing.invoice.dto.InvoiceQuoteOptionResponse;
import nz.co.fernwork.crm.invoicing.invoice.dto.InvoiceResponse;
import nz.co.fernwork.crm.invoicing.invoice.dto.RecordInvoicePaymentRequest;
import nz.co.fernwork.crm.invoicing.invoice.dto.UpdateInvoiceRequest;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Invoices made in Xero from projects the member may open (docs/adr/0009). */
@RestController
@RequestMapping("/api/v1/invoices")
class InvoiceController {

    private final InvoiceService invoiceService;
    private final InvoiceActionService invoiceActionService;
    private final OwnInvoiceService ownInvoiceService;

    InvoiceController(
            InvoiceService invoiceService,
            InvoiceActionService invoiceActionService,
            OwnInvoiceService ownInvoiceService) {
        this.ownInvoiceService = ownInvoiceService;
        this.invoiceService = invoiceService;
        this.invoiceActionService = invoiceActionService;
    }

    /** The invoices of a project, newest first. */
    @GetMapping
    PageResponse<InvoiceResponse> listInvoices(
            @RequestParam UUID projectId,
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE) @Min(1) int page,
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE_SIZE) @Min(1) @Max(PageParams.MAX_PAGE_SIZE)
                    int pageSize) {
        return invoiceService.list(projectId, new PageParams(page, pageSize));
    }

    /** The invoices of all projects the member may open, newest first; without a status all but the deleted. */
    @GetMapping("/overview")
    PageResponse<InvoiceListItemResponse> listAllInvoices(
            @RequestParam Optional<InvoiceStatus> status,
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE) @Min(1) int page,
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE_SIZE) @Min(1) @Max(PageParams.MAX_PAGE_SIZE)
                    int pageSize) {
        return invoiceService.overview(status, new PageParams(page, pageSize));
    }

    @GetMapping("/counts")
    InvoiceCountsResponse getInvoiceCounts() {
        return invoiceService.counts();
    }

    /** What the form for a payment offers; refresh reads the bank accounts anew. */
    @GetMapping("/{id}/payment-form")
    InvoicePaymentFormResponse getInvoicePaymentForm(
            @PathVariable UUID id, @RequestParam(defaultValue = "false") boolean refresh) {
        return invoiceActionService.paymentForm(id, refresh);
    }

    /** Submits, approves, moves back to draft, voids or deletes an invoice, in Xero and here. */
    @PostMapping("/{id}/status")
    InvoiceResponse changeInvoiceStatus(@PathVariable UUID id, @Valid @RequestBody ChangeInvoiceStatusRequest body) {
        return invoiceActionService.changeStatus(id, body);
    }

    /** Books a payment of the customer in Xero. */
    @PostMapping("/{id}/payments")
    InvoiceResponse recordInvoicePayment(@PathVariable UUID id, @Valid @RequestBody RecordInvoicePaymentRequest body) {
        return invoiceActionService.recordPayment(id, body);
    }

    /** Takes back a payment recorded by mistake on an invoice made in the CRM. */
    @DeleteMapping("/{id}/payments/{paymentId}")
    InvoiceResponse removeInvoicePayment(@PathVariable UUID id, @PathVariable UUID paymentId) {
        return ownInvoiceService.removePayment(id, paymentId);
    }

    /** Changes a draft made in the CRM. */
    @PutMapping("/{id}")
    InvoiceResponse updateInvoice(@PathVariable UUID id, @Valid @RequestBody UpdateInvoiceRequest body) {
        return ownInvoiceService.update(id, body);
    }

    /** The PDF of an invoice made in the CRM. */
    @GetMapping(value = "/{id}/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    ResponseEntity<byte[]> getInvoicePdf(@PathVariable UUID id) {
        OwnInvoiceService.Pdf pdf = ownInvoiceService.pdf(id);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment()
                                .filename(pdf.fileName(), StandardCharsets.UTF_8)
                                .build()
                                .toString())
                .body(pdf.content());
    }

    /** The quotes of a project that an invoice can be made from. */
    @GetMapping("/quote-options")
    PageResponse<InvoiceQuoteOptionResponse> listInvoiceQuoteOptions(
            @RequestParam UUID projectId,
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE) @Min(1) int page,
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE_SIZE) @Min(1) @Max(PageParams.MAX_PAGE_SIZE)
                    int pageSize) {
        return invoiceService.quoteOptions(projectId, new PageParams(page, pageSize));
    }

    /** What the invoice form offers, from the connected Xero organisation; refresh reads it anew. */
    @GetMapping("/form")
    InvoiceFormResponse getInvoiceForm(@RequestParam(defaultValue = "false") boolean refresh) {
        return invoiceService.form(refresh);
    }

    /** One whole invoice with its lines, as Xero has it now. */
    @GetMapping("/{id}/document")
    InvoiceDocumentResponse getInvoiceDocument(@PathVariable UUID id) {
        return invoiceService.document(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    InvoiceResponse createInvoice(@Valid @RequestBody CreateInvoiceRequest body) {
        return invoiceService.create(body);
    }

    /** Tries again to make an invoice that failed. */
    @PostMapping("/{id}/retry")
    InvoiceResponse retryInvoice(@PathVariable UUID id) {
        return invoiceService.retry(id);
    }

    /** Asks Xero about the open invoices of the business now. */
    @PostMapping("/sync")
    @ResponseStatus(HttpStatus.ACCEPTED)
    void syncInvoices() {
        invoiceService.syncNow();
    }

    /** Clears the sync cursor and asks Xero about every open invoice by id now; for members who manage settings. */
    @PostMapping("/full-sync")
    @ResponseStatus(HttpStatus.ACCEPTED)
    void fullSyncInvoices() {
        invoiceService.fullSyncNow();
    }

    /** Asks Xero about this invoice now and returns what it says. */
    @PostMapping("/{id}/refresh")
    InvoiceResponse refreshInvoice(@PathVariable UUID id) {
        return invoiceActionService.refresh(id);
    }
}
