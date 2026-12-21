package nz.co.fernwork.crm.sales.spi;

import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.sales.customer.CustomerService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CustomerMarketingService {
    private final CustomerService customerService;

    CustomerMarketingService(CustomerService customerService) {
        this.customerService = customerService;
    }

    /** Lock the customer first and keep the lock through provider submission. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<EmailContact> lockEmailContact(UUID customerId) {
        return customerService.lockMarketingContact(customerId);
    }

    /** Called with a tenant resolved from a recipient token or an authenticated provider callback. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void unsubscribe(UUID customerId, boolean complaint) {
        customerService.unsubscribeMarketing(customerId, complaint);
    }

    public record EmailContact(
            String name, Optional<String> address, boolean subscribed, Optional<UUID> ownerId, Optional<UUID> teamId) {}
}
