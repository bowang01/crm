package nz.co.fernwork.crm.sales.customer;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface CustomerRepository extends Repository<Customer, UUID> {

    Customer save(Customer customer);

    /**
     * The customer locked for the change, within the access scope. Always the first lock of a
     * transaction (docs/architecture.md, "Records of one customer").
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select customer from Customer customer where customer.id = :id")
    Optional<Customer> findAndLockById(UUID id);

    /**
     * The customer locked for the change, whoever owns it: native SQL, so the access-scope filter does not
     * apply and the tenant and soft-delete conditions are written here. Only for the reviewed exceptions of
     * docs/architecture.md that need a customer of a colleague (a new lead for a known person, a change to
     * a lead of a colleague's customer).
     */
    @Query(value = """
            select * from customers
            where tenant_id = :tenantId and id = :id and deleted_at is null
            for update
            """, nativeQuery = true)
    Optional<Customer> findAndLockIgnoringScope(UUID tenantId, UUID id);

    /** The email consent of a customer, without a lock and ignoring the access scope. Native: the tenant is written here. */
    @Query(value = """
            select email_consent from customers
            where tenant_id = :tenantId and id = :id and deleted_at is null
            """, nativeQuery = true)
    Optional<String> findEmailConsentIgnoringScope(UUID tenantId, UUID id);

    void flush();
}
