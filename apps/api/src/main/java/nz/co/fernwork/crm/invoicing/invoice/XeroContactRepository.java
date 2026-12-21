package nz.co.fernwork.crm.invoicing.invoice;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface XeroContactRepository extends Repository<XeroContact, UUID> {

    XeroContact save(XeroContact contact);

    @Query(
            "select contact from XeroContact contact where contact.customerId = :customerId and contact.xeroTenantId = :xeroTenantId")
    Optional<XeroContact> findByCustomer(UUID customerId, String xeroTenantId);

    void flush();
}
