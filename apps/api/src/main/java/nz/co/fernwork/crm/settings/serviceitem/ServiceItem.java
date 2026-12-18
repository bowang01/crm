package nz.co.fernwork.crm.settings.serviceitem;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import nz.co.fernwork.crm.shared.persistence.BaseEntity;

/**
 * A service of the price list, priced without GST. Standard quotes and quote lines use it; one in use
 * can be hidden, not deleted. Quote lines copy its name and price, so a change does not alter them.
 */
@Entity
@Table(name = "services")
public class ServiceItem extends BaseEntity {

    @Column(name = "name", nullable = false, length = 200)
    private String name;

    @Column(name = "unit", length = 30)
    private String unit;

    @Column(name = "unit_price", nullable = false, precision = 18, scale = 2)
    private BigDecimal unitPrice;

    @Column(name = "is_active", nullable = false)
    private boolean active;

    protected ServiceItem() {}

    ServiceItem(String name, String unit, BigDecimal unitPrice) {
        this.name = name;
        this.unit = unit;
        this.unitPrice = unitPrice;
        this.active = true;
    }

    /** unit is null when the service has none. */
    void change(String newName, String newUnit, BigDecimal newUnitPrice, boolean newActive) {
        name = newName;
        unit = newUnit;
        unitPrice = newUnitPrice;
        active = newActive;
    }

    void delete(Instant now) {
        markDeleted(now);
    }

    public boolean isActive() {
        return active;
    }
}
