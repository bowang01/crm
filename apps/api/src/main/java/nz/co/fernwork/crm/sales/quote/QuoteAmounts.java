package nz.co.fernwork.crm.sales.quote;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;

/** Amounts for a quote, calculated in cents without floating-point arithmetic. */
record QuoteAmounts(List<BigDecimal> lineTotals, BigDecimal subtotal, BigDecimal gst, BigDecimal total) {

    private static final BigDecimal REGISTERED_GST_RATE = new BigDecimal("0.1500");
    private static final BigDecimal NO_GST_RATE = new BigDecimal("0.0000");

    /** Amounts are numeric(18,2): at most 16 digits before the point. */
    private static final BigDecimal LIMIT = BigDecimal.TEN.pow(16);

    record Line(BigDecimal quantity, BigDecimal unitPrice) {}

    static BigDecimal gstRate(boolean registered) {
        return registered ? REGISTERED_GST_RATE : NO_GST_RATE;
    }

    static QuoteAmounts calculate(List<Line> lines, BigDecimal gstRate) {
        List<BigDecimal> totals = lines.stream()
                .map(line -> money(line.quantity().multiply(line.unitPrice())))
                .toList();
        BigDecimal subtotal = totals.stream().reduce(new BigDecimal("0.00"), BigDecimal::add);
        BigDecimal gst = money(subtotal.multiply(gstRate));
        BigDecimal total = subtotal.add(gst);
        if (total.compareTo(LIMIT) >= 0) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "The quote total is too large");
        }
        return new QuoteAmounts(totals, subtotal, gst, total);
    }

    private static BigDecimal money(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }
}
