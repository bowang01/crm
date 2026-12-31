package nz.co.fernwork.crm.invoicing.provider;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import nz.co.fernwork.crm.invoicing.provider.XeroInvoiceSettings.Account;
import nz.co.fernwork.crm.invoicing.provider.XeroInvoiceSettings.BrandingTheme;
import nz.co.fernwork.crm.invoicing.provider.XeroInvoiceSettings.Item;
import nz.co.fernwork.crm.invoicing.provider.XeroInvoiceSettings.PaymentAccount;
import nz.co.fernwork.crm.invoicing.provider.XeroInvoiceSettings.TaxRate;
import nz.co.fernwork.crm.invoicing.provider.XeroInvoiceSettings.TrackingCategory;
import nz.co.fernwork.crm.invoicing.provider.XeroInvoiceSettings.TrackingOption;
import tools.jackson.databind.JsonNode;

/** Reads the lists of the invoice form from Xero's answers, keeping only what a sales invoice can use. */
final class RealXeroSettingsParser {

    private RealXeroSettingsParser() {}

    /** In the order of Xero; the first is the organisation's default. */
    static List<BrandingTheme> brandingThemes(JsonNode answer) {
        List<JsonNode> nodes = new ArrayList<>();
        answer.path("BrandingThemes").forEach(nodes::add);
        return nodes.stream()
                .filter(node -> node.hasNonNull("BrandingThemeID"))
                .sorted(Comparator.comparingInt(node -> node.path("SortOrder").asInt(0)))
                .map(node -> new BrandingTheme(
                        node.get("BrandingThemeID").asString(),
                        node.path("Name").asString("")))
                .toList();
    }

    /** Without bank accounts and the accounts Xero runs itself (GST, debtors), which refuse invoice lines. */
    static List<Account> accounts(JsonNode answer) {
        List<Account> accounts = new ArrayList<>();
        for (JsonNode node : answer.path("Accounts")) {
            if (active(node)
                    && RealXeroClient.text(node, "Code").isPresent()
                    && RealXeroClient.text(node, "SystemAccount").isEmpty()
                    && !"BANK".equals(node.path("Type").asString(""))) {
                accounts.add(new Account(
                        node.get("Code").asString(),
                        node.path("Name").asString(""),
                        RealXeroClient.text(node, "TaxType")));
            }
        }
        accounts.sort(Comparator.comparing(Account::code));
        return accounts;
    }

    /** Bank accounts, and others for which "enable payments to this account" is on in Xero. */
    static List<PaymentAccount> paymentAccounts(JsonNode answer) {
        List<PaymentAccount> accounts = new ArrayList<>();
        for (JsonNode node : answer.path("Accounts")) {
            if (active(node)
                    && node.hasNonNull("AccountID")
                    && ("BANK".equals(node.path("Type").asString("")) || isTrue(node, "EnablePaymentsToAccount"))) {
                accounts.add(new PaymentAccount(
                        node.get("AccountID").asString(), node.path("Name").asString("")));
            }
        }
        accounts.sort(Comparator.comparing(PaymentAccount::name));
        return accounts;
    }

    static List<TaxRate> taxRates(JsonNode answer) {
        List<TaxRate> rates = new ArrayList<>();
        for (JsonNode node : answer.path("TaxRates")) {
            if (active(node) && node.hasNonNull("TaxType") && isTrue(node, "CanApplyToRevenue")) {
                rates.add(new TaxRate(
                        node.get("TaxType").asString(),
                        node.path("Name").asString(""),
                        RealXeroClient.number(node, "EffectiveRate").orElse(BigDecimal.ZERO)));
            }
        }
        return rates;
    }

    static List<Item> items(JsonNode answer) {
        List<Item> items = new ArrayList<>();
        for (JsonNode node : answer.path("Items")) {
            if (RealXeroClient.text(node, "Code").isEmpty() || (node.hasNonNull("IsSold") && !isTrue(node, "IsSold"))) {
                continue;
            }
            JsonNode sales = node.path("SalesDetails");
            items.add(new Item(
                    node.get("Code").asString(),
                    node.path("Name").asString(""),
                    RealXeroClient.text(node, "Description"),
                    RealXeroClient.number(sales, "UnitPrice"),
                    RealXeroClient.text(sales, "AccountCode"),
                    RealXeroClient.text(sales, "TaxType")));
        }
        items.sort(Comparator.comparing(Item::code));
        return items;
    }

    static List<TrackingCategory> trackingCategories(JsonNode answer) {
        List<TrackingCategory> categories = new ArrayList<>();
        for (JsonNode node : answer.path("TrackingCategories")) {
            if (!active(node) || !node.hasNonNull("TrackingCategoryID")) {
                continue;
            }
            List<TrackingOption> options = new ArrayList<>();
            for (JsonNode option : node.path("Options")) {
                if (active(option) && option.hasNonNull("TrackingOptionID")) {
                    options.add(new TrackingOption(
                            option.get("TrackingOptionID").asString(),
                            option.path("Name").asString("")));
                }
            }
            categories.add(new TrackingCategory(
                    node.get("TrackingCategoryID").asString(), node.path("Name").asString(""), options));
        }
        return categories;
    }

    private static boolean active(JsonNode node) {
        return "ACTIVE".equals(node.path("Status").asString("ACTIVE"));
    }

    /** Xero writes booleans as true or as "true". */
    private static boolean isTrue(JsonNode node, String field) {
        return "true".equalsIgnoreCase(node.path(field).asString(""));
    }
}
