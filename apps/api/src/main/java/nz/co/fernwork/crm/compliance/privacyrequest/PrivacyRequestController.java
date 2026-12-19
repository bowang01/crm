package nz.co.fernwork.crm.compliance.privacyrequest;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.util.UUID;
import nz.co.fernwork.crm.compliance.privacyrequest.dto.CorrectPersonRequest;
import nz.co.fernwork.crm.compliance.privacyrequest.dto.CreatePrivacyRequestRequest;
import nz.co.fernwork.crm.compliance.privacyrequest.dto.DeclinePrivacyRequestRequest;
import nz.co.fernwork.crm.compliance.privacyrequest.dto.PersonMatchResponse;
import nz.co.fernwork.crm.compliance.privacyrequest.dto.PrivacyRequestResponse;
import nz.co.fernwork.crm.compliance.privacyrequest.dto.PurgePersonRequest;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Requests of people to see, correct or delete their data. Admins only. */
@RestController
@RequestMapping("/api/v1/privacy-requests")
class PrivacyRequestController {

    private final PrivacyRequestService privacyRequestService;

    PrivacyRequestController(PrivacyRequestService privacyRequestService) {
        this.privacyRequestService = privacyRequestService;
    }

    /** Newest first. */
    @GetMapping
    PageResponse<PrivacyRequestResponse> listPrivacyRequests(
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE) @Min(1) int page,
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE_SIZE) @Min(1) @Max(PageParams.MAX_PAGE_SIZE)
                    int pageSize) {
        return privacyRequestService.list(new PageParams(page, pageSize));
    }

    /** Customers whose name, email or phone contains the text, deleted ones too. At most 20. */
    @GetMapping("/people")
    PageResponse<PersonMatchResponse> searchPeople(@RequestParam @Size(min = 2, max = 100) String search) {
        return privacyRequestService.searchPeople(search);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    PrivacyRequestResponse createPrivacyRequest(@Valid @RequestBody CreatePrivacyRequestRequest request) {
        return privacyRequestService.create(request);
    }

    /** A ZIP with data.json and the files of the person. Completes an open request. */
    @GetMapping(value = "/{id}/export", produces = "application/zip")
    ResponseEntity<InputStreamResource> exportPersonData(@PathVariable UUID id) throws IOException {
        PrivacyRequestService.PersonExport export = privacyRequestService.export(id);
        // Read the size first: on Linux the file is unlinked as soon as it is opened for delete-on-close
        long size = Files.size(export.file());
        // The temporary file goes away when the response has been sent
        InputStreamResource body = new InputStreamResource(
                Files.newInputStream(export.file(), StandardOpenOption.READ, StandardOpenOption.DELETE_ON_CLOSE));
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("application/zip"))
                .contentLength(size)
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment()
                                .filename("person-data.zip")
                                .build()
                                .toString())
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(body);
    }

    @PostMapping("/{id}/correction")
    PrivacyRequestResponse correctPersonData(@PathVariable UUID id, @Valid @RequestBody CorrectPersonRequest request) {
        return privacyRequestService.correct(id, request);
    }

    @PostMapping("/{id}/purge")
    PrivacyRequestResponse purgePersonData(@PathVariable UUID id, @Valid @RequestBody PurgePersonRequest request) {
        return privacyRequestService.purge(id);
    }

    @PostMapping("/{id}/decline")
    PrivacyRequestResponse declinePrivacyRequest(
            @PathVariable UUID id, @Valid @RequestBody DeclinePrivacyRequestRequest request) {
        return privacyRequestService.decline(id, request);
    }
}
