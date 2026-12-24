package nz.co.fernwork.crm.invoicing.invoice;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;

/**
 * What an invoice comes to, calculated like Xero does (docs/domain-model.md, "Invoices"): each line is rounded to
 * cents after its discount, GST is calculated and rounded for each line, and the totals are sums. A quote rounds
 * GST once on its subtotal, so an invoice can differ from it by a cent or more.
 */
record InvoiceAmounts(BigDecimal subtotal, BigDecimal gst, BigDecimal total, List<LineAmount> lines) {

    /** The most Xero accepts. */
    private static final BigDecimal MAX_TOTAL = new BigDecimal("9999999999.99");

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    record LineAmount(BigDecimal amount, BigDecimal gst) {}

    /** VALIDATION_FAILED when nothing is left to invoice, or more than Xero accepts. */
    static InvoiceAmounts of(List<InvoiceLine> lines, InvoiceTaxMode taxMode) {
        List<LineAmount> amounts = lineAmounts(lines, taxMode);
        BigDecimal sum = BigDecimal.ZERO.setScale(2);
        BigDecimal gst = BigDecimal.ZERO.setScale(2);
        for (LineAmount amount : amounts) {
            sum = sum.add(amount.amount());
            gst = gst.add(amount.gst());
        }
        BigDecimal subtotal = taxMode == InvoiceTaxMode.INCLUSIVE ? sum.subtract(gst) : sum;
        BigDecimal total = subtotal.add(gst);
        if (subtotal.signum() <= 0 || total.signum() <= 0) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "The invoice must come to more than zero");
        }
        if (total.compareTo(MAX_TOTAL) > 0) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "The invoice is more than Xero accepts");
        }
        return new InvoiceAmounts(subtotal, gst, total, amounts);
    }

    static List<LineAmount> lineAmounts(List<InvoiceLine> lines, InvoiceTaxMode taxMode) {
        return lines.stream().map(line -> lineAmount(line, taxMode)).toList();
    }

    private static LineAmount lineAmount(InvoiceLine line, InvoiceTaxMode taxMode) {
        BigDecimal amount = line.quantity()
                .multiply(line.unitPrice())
                .multiply(HUNDRED.subtract(line.discountPercent()))
                .divide(HUNDRED, 2, RoundingMode.HALF_UP);
        BigDecimal gst = switch (taxMode) {
            case NO_TAX -> BigDecimal.ZERO.setScale(2);
            case EXCLUSIVE -> amount.multiply(line.taxRate()).divide(HUNDRED, 2, RoundingMode.HALF_UP);
            case INCLUSIVE ->
                amount.subtract(amount.multiply(HUNDRED).divide(HUNDRED.add(line.taxRate()), 2, RoundingMode.HALF_UP));
        };
        return new LineAmount(amount, gst);
    }

    /** The subtotal as a percentage of the quote's; 100 for a quote that came to nothing. */
    BigDecimal shareOf(BigDecimal quoteSubtotal) {
        if (quoteSubtotal.signum() <= 0) {
            return HUNDRED;
        }
        return subtotal.multiply(HUNDRED)
                .divide(quoteSubtotal, 2, RoundingMode.HALF_UP)
                .min(new BigDecimal("9999999.99"));
    }
}
