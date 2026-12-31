package nz.co.fernwork.crm.settings.quotepackage;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import nz.co.fernwork.crm.shared.persistence.BaseEntity;

/** A service of a standard quote, with its quantity. Saving a standard quote replaces all its lines. */
@Entity
@Table(name = "quote_package_lines")
public class QuotePackageLine extends BaseEntity {

    @Column(name = "package_id", nullable = false, updatable = false)
    private UUID packageId;

    @Column(name = "service_id", nullable = false, updatable = false)
    private UUID serviceId;

    @Column(name = "line_no", nullable = false, updatable = false)
    private int lineNo;

    @Column(name = "quantity", nullable = false, updatable = false, precision = 12, scale = 3)
    private BigDecimal quantity;

    protected QuotePackageLine() {}

    QuotePackageLine(UUID packageId, UUID serviceId, int lineNo, BigDecimal quantity) {
        this.packageId = packageId;
        this.serviceId = serviceId;
        this.lineNo = lineNo;
        this.quantity = quantity;
    }

    void delete(Instant now) {
        markDeleted(now);
    }

    UUID getServiceId() {
        return serviceId;
    }
}
