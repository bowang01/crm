package nz.co.fernwork.crm.invoicing.provider;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

/**
 * The lists of a Xero organisation that its invoice form offers (docs/adr/0009, "The form"). Only what is in use:
 * archived and deleted entries are left out.
 */
public record XeroInvoiceSettings(
        List<BrandingTheme> brandingThemes,
        List<Account> accounts,
        List<TaxRate> taxRates,
        List<Item> items,
        List<TrackingCategory> trackingCategories,
        List<PaymentAccount> paymentAccounts) {

    public record BrandingTheme(String id, String name) {}

    public record Account(String code, String name, Optional<String> taxType) {}

    /** An account that payments can be booked on: a bank account, or one that Xero was told to allow. */
    public record PaymentAccount(String id, String name) {}

    /** A tax rate for sales; the rate is a percentage, 15 for 15%. */
    public record TaxRate(String taxType, String name, BigDecimal ratePercent) {}

    public record Item(
            String code,
            String name,
            Optional<String> description,
            Optional<BigDecimal> unitPrice,
            Optional<String> accountCode,
            Optional<String> taxType) {}

    /** A way the business splits its sales, such as Region. Xero allows two at a time. */
    public record TrackingCategory(String id, String name, List<TrackingOption> options) {}

    public record TrackingOption(String id, String name) {}
}
