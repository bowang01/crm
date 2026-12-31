package nz.co.fernwork.crm.invoicing.invoice;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import nz.co.fernwork.crm.invoicing.connection.InvoiceFormField;
import nz.co.fernwork.crm.invoicing.invoice.InvoiceAmounts.LineAmount;
import nz.co.fernwork.crm.invoicing.invoice.InvoiceFormService.Lists;
import nz.co.fernwork.crm.invoicing.invoice.dto.InvoiceDocumentResponse;
import nz.co.fernwork.crm.invoicing.invoice.dto.InvoiceDocumentResponse.InvoiceDocumentLine;
import nz.co.fernwork.crm.invoicing.invoice.dto.InvoiceDocumentResponse.InvoiceDocumentPayment;
import nz.co.fernwork.crm.invoicing.invoice.dto.InvoiceDocumentResponse.InvoiceDocumentTracking;
import nz.co.fernwork.crm.invoicing.invoice.dto.InvoiceFormResponse;
import nz.co.fernwork.crm.invoicing.provider.XeroClient.XeroInvoice;
import nz.co.fernwork.crm.invoicing.provider.XeroInvoiceDocument;
import nz.co.fernwork.crm.invoicing.provider.XeroInvoiceSettings;
import nz.co.fernwork.crm.settings.spi.InvoiceLetterheadService.InvoiceLetterhead;

/** Builds the answers of the invoice form and the invoice page. */
final class InvoiceDocuments {

    /** The tax rates of an invoice made in the CRM. */
    private static final List<InvoiceFormResponse.InvoiceTaxRate> OWN_TAX_RATES = List.of(
            new InvoiceFormResponse.InvoiceTaxRate(InvoiceContent.GST_ON_INCOME, "15% GST", new BigDecimal("15")),
            new InvoiceFormResponse.InvoiceTaxRate(InvoiceContent.NO_GST, "No GST", BigDecimal.ZERO));

    private InvoiceDocuments() {}

    /** The form of a business without Xero. */
    static InvoiceFormResponse ownForm(InvoiceLetterhead business, LocalDate today, int paymentDays) {
        return new InvoiceFormResponse(
                Optional.empty(),
                InvoiceSource.CRM,
                business.gstRegistered(),
                business.bankAccount().isEmpty(),
                business.currency(),
                today,
                paymentDays,
                "",
                ownHidden(business.gstRegistered()),
                List.of(),
                List.of(),
                OWN_TAX_RATES,
                List.of(),
                List.of());
    }

    /** What only Xero has, and GST for a business that does not charge it. */
    private static List<InvoiceFormField> ownHidden(boolean gst) {
        List<InvoiceFormField> hidden = new ArrayList<>(List.of(
                InvoiceFormField.BRANDING_THEME,
                InvoiceFormField.ITEM,
                InvoiceFormField.ACCOUNT,
                InvoiceFormField.TRACKING));
        if (!gst) {
            hidden.add(InvoiceFormField.TAX_RATE);
            hidden.add(InvoiceFormField.TAX_AMOUNT);
        }
        return hidden;
    }

    static InvoiceFormResponse form(
            Lists lists, InvoiceLetterhead business, String currency, LocalDate today, int paymentDays) {
        XeroInvoiceSettings settings = lists.settings()
                .orElseGet(() ->
                        new XeroInvoiceSettings(List.of(), List.of(), List.of(), List.of(), List.of(), List.of()));
        return new InvoiceFormResponse(
                lists.problem().map(Enum::name),
                InvoiceSource.XERO,
                business.gstRegistered(),
                business.bankAccount().isEmpty(),
                currency,
                today,
                paymentDays,
                lists.connection().salesAccountCode(),
                lists.connection().hiddenInvoiceFields(),
                settings.brandingThemes().stream()
                        .map(theme -> new InvoiceFormResponse.InvoiceBrandingTheme(theme.id(), theme.name()))
                        .toList(),
                settings.accounts().stream()
                        .map(account -> new InvoiceFormResponse.InvoiceAccount(
                                account.code(), account.name(), account.taxType()))
                        .toList(),
                settings.taxRates().stream()
                        .map(rate ->
                                new InvoiceFormResponse.InvoiceTaxRate(rate.taxType(), rate.name(), rate.ratePercent()))
                        .toList(),
                settings.items().stream()
                        .map(item -> new InvoiceFormResponse.InvoiceItem(
                                item.code(),
                                item.name(),
                                item.description(),
                                item.unitPrice(),
                                item.accountCode(),
                                item.taxType()))
                        .toList(),
                settings.trackingCategories().stream()
                        .map(category -> new InvoiceFormResponse.InvoiceTrackingCategory(
                                category.id(),
                                category.name(),
                                category.options().stream()
                                        .map(option -> new InvoiceFormResponse.InvoiceTrackingOption(
                                                option.id(), option.name()))
                                        .toList()))
                        .toList());
    }

    static InvoiceDocumentResponse fromXero(Invoice own, XeroInvoiceDocument document, Optional<Lists> lists) {
        XeroInvoice invoice = document.invoice();
        return new InvoiceDocumentResponse(
                own.getId(),
                true,
                document.contactName(),
                document.date(),
                invoice.dueDate(),
                invoice.number(),
                document.reference(),
                themeName(document.brandingThemeId(), lists),
                document.currency(),
                InvoiceTaxMode.fromXero(document.lineAmountTypes()),
                document.lines().stream()
                        .map(line -> new InvoiceDocumentLine(
                                line.itemCode(),
                                line.description(),
                                line.quantity(),
                                line.unitPrice(),
                                line.discountPercent(),
                                line.accountCode().map(code -> accountName(code, lists)),
                                line.taxType(),
                                line.taxType().map(type -> taxName(type, lists)),
                                line.taxAmount(),
                                line.lineAmount(),
                                line.tracking().stream()
                                        .map(tracking ->
                                                new InvoiceDocumentTracking(tracking.category(), tracking.option()))
                                        .toList()))
                        .toList(),
                invoice.subtotal(),
                invoice.tax(),
                invoice.total(),
                invoice.amountPaid(),
                invoice.amountDue(),
                hidden(lists),
                List.of(),
                own.getVersion());
    }

    static InvoiceDocumentResponse fromCrm(
            Invoice invoice,
            List<InvoiceLine> stored,
            String contactName,
            String currency,
            Optional<Lists> lists,
            List<InvoicePayment> payments) {
        String defaultAccount =
                lists.map(known -> known.connection().salesAccountCode()).orElse("");
        List<InvoiceLine> lines = stored.stream()
                .map(line -> line.withDefaults(defaultAccount, invoice.getGstRate(), invoice.getTaxMode()))
                .toList();
        List<LineAmount> amounts = InvoiceAmounts.lineAmounts(lines, invoice.getTaxMode());
        List<InvoiceDocumentLine> shown = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            InvoiceLine line = lines.get(i);
            shown.add(new InvoiceDocumentLine(
                    line.itemCode(),
                    line.description(),
                    Optional.of(line.quantity()),
                    Optional.of(line.unitPrice()),
                    line.discountPercent(),
                    line.accountCode().filter(code -> !code.isEmpty()).map(code -> accountName(code, lists)),
                    line.taxType(),
                    line.taxType().map(type -> taxName(type, lists)),
                    amounts.get(i).gst(),
                    amounts.get(i).amount(),
                    line.tracking().stream()
                            .map(tracking -> new InvoiceDocumentTracking(tracking.category(), tracking.option()))
                            .toList()));
        }
        return new InvoiceDocumentResponse(
                invoice.getId(),
                false,
                contactName,
                invoice.getIssueDate(),
                invoice.getDueDate(),
                invoice.getInvoiceNumber(),
                invoice.getReference(),
                themeName(invoice.getBrandingThemeId(), lists),
                currency,
                invoice.getTaxMode(),
                shown,
                invoice.getSubtotal(),
                invoice.getGst(),
                invoice.getTotal(),
                invoice.getAmountPaid(),
                invoice.getAmountDue(),
                invoice.own() ? ownHidden(invoice.getTaxMode() != InvoiceTaxMode.NO_TAX) : hidden(lists),
                payments.stream()
                        .map(payment -> new InvoiceDocumentPayment(
                                payment.getId(), payment.getPaidOn(), payment.getAmount(), payment.getReference()))
                        .toList(),
                invoice.getVersion());
    }

    private static List<InvoiceFormField> hidden(Optional<Lists> lists) {
        return lists.map(known -> known.connection().hiddenInvoiceFields()).orElse(List.of());
    }

    private static Optional<String> themeName(Optional<String> id, Optional<Lists> lists) {
        return id.flatMap(theme -> lists.flatMap(Lists::settings).stream()
                .flatMap(settings -> settings.brandingThemes().stream())
                .filter(known -> known.id().equals(theme))
                .map(XeroInvoiceSettings.BrandingTheme::name)
                .findFirst());
    }

    /** "200 - Sales" like in Xero, or only the code. */
    private static String accountName(String code, Optional<Lists> lists) {
        return lists.flatMap(Lists::settings).stream()
                .flatMap(settings -> settings.accounts().stream())
                .filter(account -> account.code().equals(code))
                .map(account -> code + " - " + account.name())
                .findFirst()
                .orElse(code);
    }

    private static String taxName(String taxType, Optional<Lists> lists) {
        return lists.flatMap(Lists::settings).stream()
                .flatMap(settings -> settings.taxRates().stream())
                .filter(rate -> rate.taxType().equals(taxType))
                .map(XeroInvoiceSettings.TaxRate::name)
                .findFirst()
                .orElseGet(() -> OWN_TAX_RATES.stream()
                        .filter(rate -> rate.taxType().equals(taxType))
                        .map(InvoiceFormResponse.InvoiceTaxRate::name)
                        .findFirst()
                        .orElse(taxType));
    }
}
