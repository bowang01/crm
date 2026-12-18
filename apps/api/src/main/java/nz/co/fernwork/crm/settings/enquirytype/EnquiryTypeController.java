package nz.co.fernwork.crm.settings.enquirytype;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.settings.enquirytype.dto.CreateEnquiryTypeRequest;
import nz.co.fernwork.crm.settings.enquirytype.dto.EnquiryTypeResponse;
import nz.co.fernwork.crm.settings.enquirytype.dto.UpdateEnquiryTypeRequest;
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

/** Every member reads the sources; changes need the role switch "settings". */
@RestController
@RequestMapping("/api/v1/enquiry-types")
class EnquiryTypeController {

    private final EnquiryTypeService enquiryTypeService;

    EnquiryTypeController(EnquiryTypeService enquiryTypeService) {
        this.enquiryTypeService = enquiryTypeService;
    }

    @GetMapping
    PageResponse<EnquiryTypeResponse> listEnquiryTypes(
            @RequestParam Optional<Boolean> active,
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE) @Min(1) int page,
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE_SIZE) @Min(1) @Max(PageParams.MAX_PAGE_SIZE)
                    int pageSize) {
        return enquiryTypeService.list(active, new PageParams(page, pageSize));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    EnquiryTypeResponse createEnquiryType(@Valid @RequestBody CreateEnquiryTypeRequest body) {
        return enquiryTypeService.create(body);
    }

    @PutMapping("/{id}")
    EnquiryTypeResponse updateEnquiryType(@PathVariable UUID id, @Valid @RequestBody UpdateEnquiryTypeRequest body) {
        return enquiryTypeService.update(id, body);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteEnquiryType(@PathVariable UUID id) {
        enquiryTypeService.delete(id);
    }
}
