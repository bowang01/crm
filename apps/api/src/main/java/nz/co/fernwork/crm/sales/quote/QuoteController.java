package nz.co.fernwork.crm.sales.quote;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import nz.co.fernwork.crm.sales.quote.QuoteService.QuotePdf;
import nz.co.fernwork.crm.sales.quote.dto.ChangeQuoteStatusRequest;
import nz.co.fernwork.crm.sales.quote.dto.CreateQuoteRequest;
import nz.co.fernwork.crm.sales.quote.dto.QuoteListItemResponse;
import nz.co.fernwork.crm.sales.quote.dto.QuoteResponse;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Quotes on leads the member may open. A sent quote cannot be changed; only its status can. */
@RestController
@RequestMapping("/api/v1/quotes")
class QuoteController {

    private final QuoteService quoteService;

    QuoteController(QuoteService quoteService) {
        this.quoteService = quoteService;
    }

    /** The quotes of one lead, newest first. */
    @GetMapping
    PageResponse<QuoteListItemResponse> listQuotes(
            @RequestParam UUID leadId,
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE) @Min(1) int page,
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE_SIZE) @Min(1) @Max(PageParams.MAX_PAGE_SIZE)
                    int pageSize) {
        return quoteService.listForLead(leadId, new PageParams(page, pageSize));
    }

    @GetMapping("/{id}")
    QuoteResponse getQuote(@PathVariable UUID id) {
        return quoteService.get(id);
    }

    /** The quote as a PDF, to save or send; made on request from the quote as it was sent. */
    @GetMapping(value = "/{id}/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    ResponseEntity<byte[]> getQuotePdf(@PathVariable UUID id) {
        QuotePdf pdf = quoteService.pdf(id);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment()
                                .filename("Quote " + pdf.number() + ".pdf", StandardCharsets.UTF_8)
                                .build()
                                .toString())
                .body(pdf.content());
    }

    /** Sends a quote on an open lead; its total excluding GST becomes the lead's amount. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    QuoteResponse createQuote(@Valid @RequestBody CreateQuoteRequest body) {
        return quoteService.create(body);
    }

    /** The customer's answer, recorded by hand. */
    @PutMapping("/{id}/status")
    QuoteResponse changeQuoteStatus(@PathVariable UUID id, @Valid @RequestBody ChangeQuoteStatusRequest body) {
        return quoteService.changeStatus(id, body);
    }
}
