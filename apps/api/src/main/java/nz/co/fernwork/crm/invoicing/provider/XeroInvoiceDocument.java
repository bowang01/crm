package nz.co.fernwork.crm.invoicing.provider;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import nz.co.fernwork.crm.invoicing.provider.XeroClient.XeroInvoice;

/** One whole invoice as Xero has it now, with its lines, to show it in the CRM. */
public record XeroInvoiceDocument(
        XeroInvoice invoice,
        String contactName,
        LocalDate date,
        Optional<String> reference,
        Optional<String> brandingThemeId,
        String currency,
        String lineAmountTypes,
        List<Line> lines) {

    /** Quantity and prices are empty on a line that is only text. */
    public record Line(
            Optional<String> itemCode,
            String description,
            Optional<BigDecimal> quantity,
            Optional<BigDecimal> unitPrice,
            BigDecimal discountPercent,
            Optional<String> accountCode,
            Optional<String> taxType,
            BigDecimal taxAmount,
            BigDecimal lineAmount,
            List<Tracking> tracking) {}

    public record Tracking(String category, String option) {}
}
