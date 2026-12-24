package nz.co.fernwork.crm.invoicing.invoice;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import nz.co.fernwork.crm.invoicing.invoice.InvoiceLine.LineTracking;
import nz.co.fernwork.crm.invoicing.invoice.dto.CreateInvoiceRequest;
import nz.co.fernwork.crm.invoicing.invoice.dto.CreateInvoiceRequest.InvoiceLineRequest;
import nz.co.fernwork.crm.invoicing.invoice.dto.CreateInvoiceRequest.InvoiceTrackingRequest;
import nz.co.fernwork.crm.invoicing.provider.XeroInvoiceSettings;
import nz.co.fernwork.crm.invoicing.provider.XeroInvoiceSettings.TaxRate;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;

/**
 * What the member filled in, checked against the lists of the Xero organisation: a code that is not on them would
 * only be refused by Xero later. Without the lists only the CRM's defaults can be used.
 */
record InvoiceContent(
        Optional<String> reference,
        Optional<String> brandingThemeId,
        InvoiceTaxMode taxMode,
        boolean approve,
        List<InvoiceLine> lines) {

    /** The tax types of New Zealand that need no list: 15% GST on income, and no GST. */
    static final String GST_ON_INCOME = "OUTPUT2";

    static final String NO_GST = "NONE";

    /** VALIDATION_FAILED for a due date before the issue date or a value Xero does not know. */
    static InvoiceContent of(
            CreateInvoiceRequest request,
            Optional<XeroInvoiceSettings> settings,
            String defaultAccountCode,
            BigDecimal quoteGstRate) {
        if (request.dueDate().isBefore(request.issueDate())) {
            throw invalid("The due date is before the issue date");
        }
        Optional<String> theme = filled(request.brandingThemeId());
        theme.ifPresent(id -> requireKnown(
                settings,
                XeroInvoiceSettings::brandingThemes,
                known -> known.id().equals(id),
                "branding theme"));
        List<InvoiceLine> lines = request.lines().stream()
                .map(line -> line(line, request.taxMode(), settings, defaultAccountCode, quoteGstRate))
                .toList();
        return new InvoiceContent(filled(request.reference()), theme, request.taxMode(), request.approve(), lines);
    }

    /** The tax type of a line without one: the GST of the quote. */
    static String defaultTaxType(BigDecimal gstRate) {
        return gstRate.signum() > 0 ? GST_ON_INCOME : NO_GST;
    }

    private static InvoiceLine line(
            InvoiceLineRequest line,
            InvoiceTaxMode taxMode,
            Optional<XeroInvoiceSettings> settings,
            String defaultAccountCode,
            BigDecimal quoteGstRate) {
        Optional<String> itemCode = filled(line.itemCode());
        itemCode.ifPresent(code -> requireKnown(
                settings, XeroInvoiceSettings::items, item -> item.code().equals(code), "item"));
        String account = filled(line.accountCode()).orElse(defaultAccountCode);
        if (settings.isPresent() || !account.equals(defaultAccountCode)) {
            requireKnown(
                    settings,
                    XeroInvoiceSettings::accounts,
                    known -> known.code().equals(account),
                    "account");
        }
        Optional<String> taxType = taxMode == InvoiceTaxMode.NO_TAX
                ? Optional.empty()
                : Optional.of(filled(line.taxType()).orElseGet(() -> defaultTaxType(quoteGstRate)));
        return new InvoiceLine(
                itemCode,
                line.description().strip(),
                line.quantity(),
                line.unitPrice(),
                line.discountPercent().orElse(BigDecimal.ZERO),
                Optional.of(account).filter(code -> !code.equals(defaultAccountCode)),
                taxType,
                taxType.map(type -> ratePercent(type, settings)).orElse(BigDecimal.ZERO),
                tracking(line.tracking(), settings));
    }

    private static BigDecimal ratePercent(String taxType, Optional<XeroInvoiceSettings> settings) {
        Optional<BigDecimal> listed = settings.flatMap(lists -> lists.taxRates().stream()
                .filter(rate -> rate.taxType().equals(taxType))
                .map(TaxRate::ratePercent)
                .findFirst());
        return listed.orElseGet(() -> switch (taxType) {
            case GST_ON_INCOME -> new BigDecimal("15");
            case NO_GST -> BigDecimal.ZERO;
            default -> throw invalid("Xero does not have this tax rate");
        });
    }

    private static List<LineTracking> tracking(
            List<InvoiceTrackingRequest> chosen, Optional<XeroInvoiceSettings> settings) {
        Set<String> categories = new HashSet<>();
        return chosen.stream()
                .map(choice -> {
                    if (!categories.add(choice.categoryId())) {
                        throw invalid("A tracking category can be used once on a line");
                    }
                    return settings.stream()
                            .flatMap(lists -> lists.trackingCategories().stream())
                            .filter(category -> category.id().equals(choice.categoryId()))
                            .flatMap(category -> category.options().stream()
                                    .filter(option -> option.id().equals(choice.optionId()))
                                    .map(option -> new LineTracking(
                                            category.id(), category.name(), option.id(), option.name())))
                            .findFirst()
                            .orElseThrow(() -> invalid("Xero does not have this tracking option"));
                })
                .toList();
    }

    private static <T> void requireKnown(
            Optional<XeroInvoiceSettings> settings,
            Function<XeroInvoiceSettings, List<T>> list,
            Predicate<T> matches,
            String what) {
        if (settings.stream().flatMap(lists -> list.apply(lists).stream()).noneMatch(matches)) {
            throw invalid("Xero does not have this " + what);
        }
    }

    private static Optional<String> filled(Optional<String> value) {
        return value.map(String::strip).filter(text -> !text.isEmpty());
    }

    private static CrmException invalid(String message) {
        return new CrmException(ErrorCode.VALIDATION_FAILED, message);
    }
}
