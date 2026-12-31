package nz.co.fernwork.crm.settings.quotepackage;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.UUID;
import nz.co.fernwork.crm.settings.quotepackage.dto.CreateQuotePackageRequest;
import nz.co.fernwork.crm.settings.quotepackage.dto.QuotePackageResponse;
import nz.co.fernwork.crm.settings.quotepackage.dto.UpdateQuotePackageRequest;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import org.springframework.http.HttpStatus;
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

/** Standard quotes. Every member reads them; changes need the role switch "settings". */
@RestController
@RequestMapping("/api/v1/quote-packages")
class QuotePackageController {

    private final QuotePackageService quotePackageService;

    QuotePackageController(QuotePackageService quotePackageService) {
        this.quotePackageService = quotePackageService;
    }

    @GetMapping
    PageResponse<QuotePackageResponse> listQuotePackages(
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE) @Min(1) int page,
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE_SIZE) @Min(1) @Max(PageParams.MAX_PAGE_SIZE)
                    int pageSize) {
        return quotePackageService.list(new PageParams(page, pageSize));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    QuotePackageResponse createQuotePackage(@Valid @RequestBody CreateQuotePackageRequest body) {
        return quotePackageService.create(body);
    }

    @PutMapping("/{id}")
    QuotePackageResponse updateQuotePackage(@PathVariable UUID id, @Valid @RequestBody UpdateQuotePackageRequest body) {
        return quotePackageService.update(id, body);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteQuotePackage(@PathVariable UUID id) {
        quotePackageService.delete(id);
    }
}
