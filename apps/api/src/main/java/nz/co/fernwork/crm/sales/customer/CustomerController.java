package nz.co.fernwork.crm.sales.customer;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.sales.customer.dto.ChangeCustomerStageRequest;
import nz.co.fernwork.crm.sales.customer.dto.ConsentChangeResponse;
import nz.co.fernwork.crm.sales.customer.dto.CreateCustomerRequest;
import nz.co.fernwork.crm.sales.customer.dto.CustomerListItemResponse;
import nz.co.fernwork.crm.sales.customer.dto.CustomerMatchResponse;
import nz.co.fernwork.crm.sales.customer.dto.CustomerResponse;
import nz.co.fernwork.crm.sales.customer.dto.HandOverCustomerRequest;
import nz.co.fernwork.crm.sales.customer.dto.MarkPrivacyNotifiedRequest;
import nz.co.fernwork.crm.sales.customer.dto.RecordConsentRequest;
import nz.co.fernwork.crm.sales.customer.dto.UpdateCustomerRequest;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.SortDirection;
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

/** Customers within the member's access scope; Enquiry only customers are open to every member. */
@RestController
@RequestMapping("/api/v1/customers")
class CustomerController {

    private final CustomerService customerService;

    CustomerController(CustomerService customerService) {
        this.customerService = customerService;
    }

    @GetMapping
    PageResponse<CustomerListItemResponse> listCustomers(
            @RequestParam Optional<@Size(max = 100) String> q,
            @RequestParam Optional<UUID> stageId,
            @RequestParam Optional<Boolean> enquiryOnly,
            @RequestParam Optional<UUID> sourceId,
            @RequestParam Optional<UUID> ownerId,
            @RequestParam(defaultValue = "NAME") CustomerSort sort,
            @RequestParam(defaultValue = "ASC") SortDirection direction,
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE) @Min(1) int page,
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE_SIZE) @Min(1) @Max(PageParams.MAX_PAGE_SIZE)
                    int pageSize) {
        return customerService.list(
                new CustomerListFilter(q, stageId, enquiryOnly, sourceId, ownerId),
                sort,
                direction,
                new PageParams(page, pageSize));
    }

    /** The known customer a new lead with this email or phone would belong to, whoever owns it. */
    @GetMapping("/match")
    CustomerMatchResponse matchCustomer(
            @RequestParam Optional<@Email @Size(max = 256) String> email,
            @RequestParam Optional<@Size(max = 30) String> phone) {
        return customerService.findMatch(email, phone);
    }

    @GetMapping("/{id}")
    CustomerResponse getCustomer(@PathVariable UUID id) {
        return customerService.get(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    CustomerResponse createCustomer(@Valid @RequestBody CreateCustomerRequest body) {
        return customerService.create(body);
    }

    @PutMapping("/{id}")
    CustomerResponse updateCustomer(@PathVariable UUID id, @Valid @RequestBody UpdateCustomerRequest body) {
        return customerService.update(id, body);
    }

    @PutMapping("/{id}/stage")
    CustomerResponse changeCustomerStage(@PathVariable UUID id, @Valid @RequestBody ChangeCustomerStageRequest body) {
        return customerService.changeStage(id, body);
    }

    /** Marketing consent the person gave or withdrew, on one channel. */
    @PutMapping("/{id}/consent")
    CustomerResponse recordCustomerConsent(@PathVariable UUID id, @Valid @RequestBody RecordConsentRequest body) {
        return customerService.recordConsent(id, body);
    }

    @GetMapping("/{id}/consent-changes")
    PageResponse<ConsentChangeResponse> listCustomerConsentChanges(
            @PathVariable UUID id,
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE) @Min(1) int page,
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE_SIZE) @Min(1) @Max(PageParams.MAX_PAGE_SIZE)
                    int pageSize) {
        return customerService.consentChanges(id, new PageParams(page, pageSize));
    }

    @PostMapping("/{id}/privacy-notified")
    CustomerResponse markCustomerPrivacyNotified(
            @PathVariable UUID id, @Valid @RequestBody MarkPrivacyNotifiedRequest body) {
        return customerService.markPrivacyNotified(id, body);
    }

    @PostMapping("/{id}/hand-over")
    CustomerResponse handOverCustomer(@PathVariable UUID id, @Valid @RequestBody HandOverCustomerRequest body) {
        return customerService.handOver(id, body);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteCustomer(@PathVariable UUID id) {
        customerService.delete(id);
    }
}
