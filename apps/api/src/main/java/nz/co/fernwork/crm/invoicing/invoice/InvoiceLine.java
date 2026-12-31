package nz.co.fernwork.crm.invoicing.invoice;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

/**
 * One invoice line as it is stored (invoices.lines) and sent to Xero. The tax rate is a percentage. Rows from
 * before the form followed Xero hold only the description, quantity and price, so everything else may be missing.
 * A line on the default account has no account code, so trying again uses a default that was corrected meanwhile.
 */
record InvoiceLine(
        Optional<String> itemCode,
        String description,
        BigDecimal quantity,
        BigDecimal unitPrice,
        BigDecimal discountPercent,
        Optional<String> accountCode,
        Optional<String> taxType,
        BigDecimal taxRate,
        List<LineTracking> tracking) {

    /** The names are kept too: Xero wants them, and an option may be renamed later. */
    record LineTracking(String categoryId, String category, String optionId, String option) {}

    InvoiceLine {
        itemCode = itemCode == null ? Optional.empty() : itemCode;
        discountPercent = discountPercent == null ? BigDecimal.ZERO : discountPercent;
        accountCode = accountCode == null ? Optional.empty() : accountCode;
        taxType = taxType == null ? Optional.empty() : taxType;
        taxRate = taxRate == null ? BigDecimal.ZERO : taxRate;
        tracking = tracking == null ? List.of() : List.copyOf(tracking);
    }

    /** The line with the default account, and the GST of the quote when it has no tax rate of its own. */
    InvoiceLine withDefaults(String defaultAccountCode, BigDecimal gstRate, InvoiceTaxMode taxMode) {
        boolean lacksTax = taxType.isEmpty() && taxMode != InvoiceTaxMode.NO_TAX;
        return new InvoiceLine(
                itemCode,
                description,
                quantity,
                unitPrice,
                discountPercent,
                accountCode.or(() -> Optional.of(defaultAccountCode)),
                lacksTax ? Optional.of(InvoiceContent.defaultTaxType(gstRate)) : taxType,
                lacksTax ? gstRate.movePointRight(2) : taxRate,
                tracking);
    }
}
