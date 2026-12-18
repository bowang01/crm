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

    void flush();
}
