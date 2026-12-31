package nz.co.fernwork.crm.imports.importjob;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.imports.importjob.dto.ImportJobResponse;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** CSV imports, for admins and roles that manage settings. */
@RestController
@RequestMapping("/api/v1/imports")
class ImportJobController {

    private final ImportJobService importJobService;

    ImportJobController(ImportJobService importJobService) {
        this.importJobService = importJobService;
    }

    /** Newest first. */
    @GetMapping
    PageResponse<ImportJobResponse> listImports(
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE) @Min(1) int page,
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE_SIZE) @Min(1) @Max(PageParams.MAX_PAGE_SIZE)
                    int pageSize) {
        return importJobService.list(new PageParams(page, pageSize));
    }

    /**
     * Adds the customers of a CSV file (UTF-8, comma separated, at most 2000 rows and 2 MB). The first line
     * names the columns; "name" is required. Rows that fail are reported and skipped. The source is optional.
     */
    @PostMapping(value = "/customers", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    ImportJobResponse importCustomers(
            @RequestPart("file") @NotNull MultipartFile file,
            @RequestParam Optional<UUID> sourceId,
            @RequestParam Optional<@Size(max = 300) String> sourceDetail,
            @RequestParam Optional<UUID> ownerId) {
        return importJobService.importCustomers(file, sourceId, sourceDetail, ownerId);
    }
}
