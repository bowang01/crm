package nz.co.fernwork.crm.invoicing.invoice;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;

/**
 * What an invoice of a share of a quote is made of (docs/domain-model.md, "Invoices"). The whole quote keeps
 * its lines and amounts. A part of it is one line for that share of the subtotal; GST is calculated on it and
 * rounded to cents half-up, like quotes.
 */
record InvoiceAmounts(BigDecimal subtotal, BigDecimal gst, BigDecimal total, List<InvoiceLine> lines) {

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    /** One line as it is sent to Xero, excluding GST. */
    record InvoiceLine(String description, BigDecimal quantity, BigDecimal unitPrice) {}

    /**
     * VALIDATION_FAILED unless the share is above 0 and at most 100, or when it is so small that nothing is left
     * to invoice.
     */
    static InvoiceAmounts of(
            BigDecimal quoteSubtotal,
            BigDecimal quoteGst,
            BigDecimal quoteTotal,
            BigDecimal gstRate,
            List<InvoiceLine> quoteLines,
            BigDecimal sharePercent,
            String quoteNumber,
            String quoteTitle) {
        if (sharePercent.signum() <= 0 || sharePercent.compareTo(HUNDRED) > 0) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "The share must be above 0 and at most 100");
        }
        if (sharePercent.compareTo(HUNDRED) == 0) {
            return new InvoiceAmounts(quoteSubtotal, quoteGst, quoteTotal, List.copyOf(quoteLines));
        }
        BigDecimal subtotal = quoteSubtotal.multiply(sharePercent).divide(HUNDRED, 2, RoundingMode.HALF_UP);
        if (subtotal.signum() <= 0) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "Nothing is left to invoice");
        }
        BigDecimal gst = subtotal.multiply(gstRate).setScale(2, RoundingMode.HALF_UP);
        String description = shortenTo(
                sharePercent.stripTrailingZeros().toPlainString() + "% of quote " + quoteNumber + ": " + quoteTitle,
                500);
        return new InvoiceAmounts(
                subtotal, gst, subtotal.add(gst), List.of(new InvoiceLine(description, BigDecimal.ONE, subtotal)));
    }

    private static String shortenTo(String text, int max) {
        return text.length() <= max ? text : text.substring(0, max);
    }
}
