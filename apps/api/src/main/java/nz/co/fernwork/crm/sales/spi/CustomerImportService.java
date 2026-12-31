package nz.co.fernwork.crm.sales.spi;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import java.util.Comparator;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import nz.co.fernwork.crm.sales.customer.CustomerService;
import nz.co.fernwork.crm.sales.customer.dto.CreateCustomerRequest;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.springframework.stereotype.Service;

/**
 * Adds one customer of a CSV import. Each row is its own transaction (CustomerService.create), so a row that
 * fails, for example a known email, does not stop the rows around it. The rules are those of adding a
 * customer by hand: validation, one email per tenant, the source, and an owner within the role's reach.
 */
@Service
public class CustomerImportService {

    private final CustomerService customerService;
    private final Validator validator;

    CustomerImportService(CustomerService customerService, Validator validator) {
        this.customerService = customerService;
        this.validator = validator;
    }

    /** The values of one CSV row; a blank value is empty. */
    public record ImportedCustomer(
            String name,
            Optional<String> companyName,
            Optional<String> jobTitle,
            Optional<String> phone,
            Optional<String> email,
            Optional<String> addressLine1,
            Optional<String> addressLine2,
            Optional<String> suburb,
            Optional<String> city,
            Optional<String> postcode,
            Optional<String> remark) {}

    /** What went wrong with a row: the field (empty when it is the row as a whole) and a code, never the value. */
    public record RowProblem(String field, String code) {}

    /** Adds the customer; empty when it worked. The source is optional, as for a customer added by hand. */
    public Optional<RowProblem> importOne(
            ImportedCustomer row, Optional<UUID> sourceId, Optional<String> sourceDetail, Optional<UUID> ownerId) {
        CreateCustomerRequest request = new CreateCustomerRequest(
                row.name(),
                row.companyName(),
                row.jobTitle(),
                row.phone(),
                row.email(),
                row.addressLine1(),
                row.addressLine2(),
                row.suburb(),
                row.city(),
                row.postcode(),
                Optional.empty(),
                row.remark(),
                sourceId,
                sourceDetail,
                ownerId);
        Set<ConstraintViolation<CreateCustomerRequest>> violations = validator.validate(request);
        if (!violations.isEmpty()) {
            ConstraintViolation<CreateCustomerRequest> first = violations.stream()
                    .min(Comparator.comparing(
                            violation -> violation.getPropertyPath().toString()))
                    .orElseThrow();
            String path = first.getPropertyPath().toString();
            String field = path.contains(".") ? path.substring(0, path.indexOf('.')) : path;
            boolean missing = "name".equals(field) && row.name().isBlank();
            return Optional.of(new RowProblem(field, missing ? "REQUIRED" : "INVALID_VALUE"));
        }
        try {
            customerService.create(request);
            return Optional.empty();
        } catch (CrmException e) {
            String field = e.code() == ErrorCode.DUPLICATE_EMAIL ? "email" : "";
            return Optional.of(new RowProblem(field, e.code().name()));
        }
    }
}
