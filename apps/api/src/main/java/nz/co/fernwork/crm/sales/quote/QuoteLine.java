package nz.co.fernwork.crm.sales.quote;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.persistence.BaseEntity;

/** A snapshot of one line on a sent quote. */
@Entity
@Table(name = "quote_lines")
public class QuoteLine extends BaseEntity {
    @Column(name = "quote_id", nullable = false, updatable = false)
    private UUID quoteId;

    @Column(name = "service_id", updatable = false)
    private UUID serviceId;

    @Column(name = "line_no", nullable = false, updatable = false)
    private int lineNo;

    @Column(name = "description", nullable = false, updatable = false, length = 500)
    private String description;

    @Column(name = "quantity", nullable = false, updatable = false, precision = 12, scale = 3)
    private BigDecimal quantity;

    @Column(name = "unit_price", nullable = false, updatable = false, precision = 18, scale = 2)
    private BigDecimal unitPrice;

    @Column(name = "line_total", nullable = false, updatable = false, precision = 18, scale = 2)
    private BigDecimal lineTotal;

    protected QuoteLine() {}

    QuoteLine(
            UUID quoteId,
            Optional<UUID> serviceId,
            int lineNo,
            String description,
            BigDecimal quantity,
            BigDecimal unitPrice,
            BigDecimal lineTotal) {
        this.quoteId = quoteId;
        this.serviceId = serviceId.orElse(null);
        this.lineNo = lineNo;
        this.description = description;
        this.quantity = quantity;
        this.unitPrice = unitPrice;
        this.lineTotal = lineTotal;
    }
}
