package nz.co.fernwork.crm.sales.quote;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.nio.charset.StandardCharsets;
import nz.co.fernwork.crm.sales.quote.QuoteService.QuotePdf;
import nz.co.fernwork.crm.sales.quote.dto.AnswerQuoteRequest;
import nz.co.fernwork.crm.sales.quote.dto.PublicQuoteResponse;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The public page of a quote link (docs/adr/0010-delivery-wrap-up.md): no session, no CSRF token; the secret in
 * the path decides the tenant and the quote. Answers are never cached.
 */
@RestController
@RequestMapping("/api/v1/public/quotes/{token}")
class PublicQuoteController {

    private final QuoteAnswerService quoteAnswerService;

    PublicQuoteController(QuoteAnswerService quoteAnswerService) {
        this.quoteAnswerService = quoteAnswerService;
    }

    @GetMapping
    ResponseEntity<PublicQuoteResponse> getQuotePage(@PathVariable String token, HttpServletRequest request) {
        return noStore(quoteAnswerService.page(token, request.getRemoteAddr()));
    }

    @GetMapping(value = "/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    ResponseEntity<byte[]> getQuotePagePdf(@PathVariable String token, HttpServletRequest request) {
        QuotePdf pdf = quoteAnswerService.pdf(token, request.getRemoteAddr());
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .contentType(MediaType.APPLICATION_PDF)
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment()
                                .filename("Quote " + pdf.number() + ".pdf", StandardCharsets.UTF_8)
                                .build()
                                .toString())
                .body(pdf.content());
    }

    @PostMapping("/answer")
    ResponseEntity<PublicQuoteResponse> answerQuote(
            @PathVariable String token, @Valid @RequestBody AnswerQuoteRequest body, HttpServletRequest request) {
        return noStore(quoteAnswerService.answer(token, body, request.getRemoteAddr()));
    }

    private static <T> ResponseEntity<T> noStore(T body) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .header("Referrer-Policy", "no-referrer")
                .body(body);
    }
}
