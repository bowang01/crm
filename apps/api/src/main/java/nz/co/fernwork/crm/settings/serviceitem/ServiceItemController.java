package nz.co.fernwork.crm.settings.serviceitem;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.settings.serviceitem.dto.CreateServiceItemRequest;
import nz.co.fernwork.crm.settings.serviceitem.dto.ServiceItemResponse;
import nz.co.fernwork.crm.settings.serviceitem.dto.UpdateServiceItemRequest;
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

/** The price list. Every member reads it; changes need the role switch "settings". */
@RestController
@RequestMapping("/api/v1/services")
class ServiceItemController {

    private final ServiceItemService serviceItemService;

    ServiceItemController(ServiceItemService serviceItemService) {
        this.serviceItemService = serviceItemService;
    }

    /** search finds names that contain it, case ignored. */
    @GetMapping
    PageResponse<ServiceItemResponse> listServices(
            @RequestParam Optional<Boolean> active,
            @RequestParam Optional<@Size(max = 100) String> search,
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE) @Min(1) int page,
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE_SIZE) @Min(1) @Max(PageParams.MAX_PAGE_SIZE)
                    int pageSize) {
        return serviceItemService.list(active, search, new PageParams(page, pageSize));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    ServiceItemResponse createService(@Valid @RequestBody CreateServiceItemRequest body) {
        return serviceItemService.create(body);
    }

    @PutMapping("/{id}")
    ServiceItemResponse updateService(@PathVariable UUID id, @Valid @RequestBody UpdateServiceItemRequest body) {
        return serviceItemService.update(id, body);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteService(@PathVariable UUID id) {
        serviceItemService.delete(id);
    }
}
