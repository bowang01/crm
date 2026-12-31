package nz.co.fernwork.crm.invoicing.invoice;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;
import nz.co.fernwork.crm.shared.persistence.BaseEntity;

/** Which Xero contact stands for a customer in a Xero organisation (docs/adr/0009). Made once, then reused. */
@Entity
@Table(name = "xero_contacts")
class XeroContact extends BaseEntity {

    @Column(name = "customer_id", nullable = false, updatable = false)
    private UUID customerId;

    @Column(name = "xero_tenant_id", nullable = false, updatable = false, length = 40)
    private String xeroTenantId;

    @Column(name = "xero_contact_id", nullable = false, updatable = false, length = 40)
    private String xeroContactId;

    protected XeroContact() {}

    XeroContact(UUID customerId, String xeroTenantId, String xeroContactId) {
        this.customerId = customerId;
        this.xeroTenantId = xeroTenantId;
        this.xeroContactId = xeroContactId;
    }

    String getXeroContactId() {
        return xeroContactId;
    }
}
