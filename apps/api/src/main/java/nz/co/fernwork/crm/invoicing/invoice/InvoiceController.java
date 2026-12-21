package nz.co.fernwork.crm.invoicing.invoice;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.UUID;
import nz.co.fernwork.crm.invoicing.invoice.dto.CreateInvoiceRequest;
import nz.co.fernwork.crm.invoicing.invoice.dto.InvoiceQuoteOptionResponse;
import nz.co.fernwork.crm.invoicing.invoice.dto.InvoiceResponse;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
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

    InvoiceController(InvoiceService invoiceService) {
        this.invoiceService = invoiceService;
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

    /** The quotes of a project that an invoice can be made from. */
    @GetMapping("/quote-options")
    PageResponse<InvoiceQuoteOptionResponse> listInvoiceQuoteOptions(
            @RequestParam UUID projectId,
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE) @Min(1) int page,
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE_SIZE) @Min(1) @Max(PageParams.MAX_PAGE_SIZE)
                    int pageSize) {
        return invoiceService.quoteOptions(projectId, new PageParams(page, pageSize));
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
}
