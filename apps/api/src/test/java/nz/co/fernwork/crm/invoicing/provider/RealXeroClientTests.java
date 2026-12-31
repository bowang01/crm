package nz.co.fernwork.crm.invoicing.provider;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import nz.co.fernwork.crm.invoicing.provider.XeroClient.XeroInvoice;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

class RealXeroClientTests {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Test
    void anInvoiceAnswerBecomesInvoicesWithXerosAmounts() {
        List<XeroInvoice> invoices = RealXeroClient.parseInvoices(JSON.readTree("""
                {"Invoices": [
                  {"InvoiceID": "a1", "InvoiceNumber": "INV-0042", "Status": "AUTHORISED",
                   "DueDateString": "2027-01-10T00:00:00", "SubTotal": 100.0, "TotalTax": 15.0,
                   "Total": 115.0, "AmountDue": 65.5, "AmountPaid": 49.5},
                  {"InvoiceID": "a2", "Status": "DRAFT", "DueDateString": "2027-02-01T00:00:00",
                   "SubTotal": 10, "TotalTax": 1.5, "Total": 11.5, "AmountDue": 11.5, "AmountPaid": 0}
                ]}
                """));

        assertThat(invoices).hasSize(2);
        XeroInvoice first = invoices.get(0);
        assertThat(first.id()).isEqualTo("a1");
        assertThat(first.number()).contains("INV-0042");
        assertThat(first.status()).isEqualTo("AUTHORISED");
        assertThat(first.dueDate()).isEqualTo(LocalDate.parse("2027-01-10"));
        assertThat(first.amountDue()).isEqualByComparingTo("65.50");
        assertThat(first.amountPaid()).isEqualByComparingTo("49.50");
        assertThat(invoices.get(1).number()).isEmpty();
    }

    @Test
    void anAnswerWithoutInvoicesOrWithHalfAnInvoiceGivesNone() {
        assertThat(RealXeroClient.parseInvoices(JSON.readTree("{}"))).isEmpty();
        assertThat(RealXeroClient.parseInvoices(JSON.readTree("{\"Invoices\": [{\"InvoiceID\": \"x\"}]}")))
                .isEmpty();
    }

    @Test
    void anInvoiceIsReadWithItsLinesAlsoALineThatIsOnlyText() {
        XeroInvoiceDocument document =
                RealXeroClient.parseDocument(JSON.readTree("""
                {"Invoices": [{"InvoiceID": "a1", "Status": "DRAFT", "Contact": {"Name": "Kim"},
                  "DateString": "2026-12-24T00:00:00", "DueDateString": "2027-01-10T00:00:00",
                  "Reference": "Q-0001", "CurrencyCode": "NZD", "LineAmountTypes": "Inclusive",
                  "LineItems": [
                    {"Description": "Work", "Quantity": 2.0, "UnitAmount": 50.5, "DiscountRate": 10.0,
                     "AccountCode": "200", "TaxType": "OUTPUT2", "TaxAmount": 11.86, "LineAmount": 90.9,
                     "Tracking": [{"Name": "Region", "Option": "North"}]},
                    {"Description": "Thank you"}]}]}
                """)).orElseThrow();

        assertThat(document.contactName()).isEqualTo("Kim");
        assertThat(document.reference()).contains("Q-0001");
        assertThat(document.brandingThemeId()).isEmpty();
        assertThat(document.lineAmountTypes()).isEqualTo("Inclusive");
        assertThat(document.lines().get(0).discountPercent()).isEqualByComparingTo("10");
        assertThat(document.lines().get(0).tracking())
                .containsExactly(new XeroInvoiceDocument.Tracking("Region", "North"));
        assertThat(document.lines().get(1).quantity()).isEmpty();
    }

    @Test
    void paymentsGoToBankAccountsAndAccountsThatAllowThem() {
        assertThat(RealXeroSettingsParser.paymentAccounts(JSON.readTree("""
                {"Accounts": [
                  {"AccountID": "s", "Code": "200", "Name": "Sales", "Status": "ACTIVE", "Type": "REVENUE",
                   "EnablePaymentsToAccount": false},
                  {"AccountID": "c", "Code": "880", "Name": "Cash", "Status": "ACTIVE", "Type": "CURRENT",
                   "EnablePaymentsToAccount": "true"},
                  {"AccountID": "b", "Name": "Bank", "Status": "ACTIVE", "Type": "BANK"},
                  {"AccountID": "o", "Name": "Old bank", "Status": "ARCHIVED", "Type": "BANK"}]}
                """)))
                .extracting(XeroInvoiceSettings.PaymentAccount::id)
                .containsExactly("b", "c");
    }

    @Test
    void theFormOffersOnlyWhatASalesInvoiceCanUse() {
        assertThat(RealXeroSettingsParser.accounts(JSON.readTree("""
                {"Accounts": [
                  {"Code": "260", "Name": "Other", "Status": "ACTIVE", "Type": "REVENUE", "TaxType": "OUTPUT2"},
                  {"Code": "200", "Name": "Sales", "Status": "ACTIVE", "Type": "SALES", "SystemAccount": ""},
                  {"Code": "090", "Name": "Bank", "Status": "ACTIVE", "Type": "BANK"},
                  {"Code": "820", "Name": "GST", "Status": "ACTIVE", "Type": "CURRLIAB", "SystemAccount": "GST"},
                  {"Code": "201", "Name": "Old", "Status": "ARCHIVED", "Type": "SALES"}]}
                """)))
                .extracting(XeroInvoiceSettings.Account::code)
                .containsExactly("200", "260");
        assertThat(RealXeroSettingsParser.taxRates(JSON.readTree("""
                {"TaxRates": [
                  {"TaxType": "OUTPUT2", "Name": "15% GST on Income", "Status": "ACTIVE",
                   "CanApplyToRevenue": "true", "EffectiveRate": "15.0000"},
                  {"TaxType": "INPUT2", "Name": "On expenses", "Status": "ACTIVE", "CanApplyToRevenue": false}]}
                """)))
                .singleElement()
                .satisfies(rate -> assertThat(rate.ratePercent()).isEqualByComparingTo("15"));
        assertThat(RealXeroSettingsParser.trackingCategories(JSON.readTree("""
                {"TrackingCategories": [
                  {"TrackingCategoryID": "r", "Name": "Region", "Status": "ACTIVE", "Options": [
                    {"TrackingOptionID": "n", "Name": "North", "Status": "ACTIVE"},
                    {"TrackingOptionID": "x", "Name": "Gone", "Status": "ARCHIVED"}]},
                  {"TrackingCategoryID": "o", "Name": "Old", "Status": "ARCHIVED", "Options": []}]}
                """)))
                .containsExactly(new XeroInvoiceSettings.TrackingCategory(
                        "r", "Region", List.of(new XeroInvoiceSettings.TrackingOption("n", "North"))));
    }

    @Test
    void onlyIdsFromXeroAreAskedAboutNotThoseOfTheLocalStandIn() {
        assertThat(RealXeroClient.isXeroId("a614b0cd-72ba-44da-a11f-758947b6a9da"))
                .isTrue();
        assertThat(RealXeroClient.isXeroId("li-a614b0cd-72ba-44da-a11f-758947b6a9da"))
                .isFalse();
    }

    @Test
    void theAuthorizationAddressAsksForTheScopesAndCarriesTheState() {
        RealXeroClient client = new RealXeroClient(
                RestClient.create(),
                RestClient.create(),
                "https://login.example/authorize",
                "client 1",
                "secret",
                "offline_access accounting.invoices");

        String url = client.authorizationUrl("https://crm.example/cb", "state1");

        assertThat(url)
                .startsWith("https://login.example/authorize?response_type=code&client_id=client+1")
                .contains("redirect_uri=https%3A%2F%2Fcrm.example%2Fcb")
                .contains("scope=offline_access+accounting.invoices")
                .contains("state=state1")
                .doesNotContain("secret");
    }

    @Test
    void theLocalStandInMakesTheSameInvoiceForTheSameKeyAndTakesPayments() {
        LocalXeroClient client = new LocalXeroClient();
        XeroClient.InvoiceDraft draft = new XeroClient.InvoiceDraft(
                "c1",
                LocalDate.parse("2026-12-22"),
                LocalDate.parse("2027-01-11"),
                "NZD",
                Optional.empty(),
                Optional.empty(),
                "Exclusive",
                false,
                List.of(new XeroClient.DraftLine(
                        Optional.empty(),
                        "Work",
                        java.math.BigDecimal.ONE,
                        new java.math.BigDecimal("100.00"),
                        java.math.BigDecimal.ZERO,
                        "200",
                        Optional.of("OUTPUT2"),
                        List.of())));

        XeroInvoice first = client.createInvoice("t", "o", draft, "key-1");
        XeroInvoice again = client.createInvoice("t", "o", draft, "key-1");

        assertThat(again.id()).isEqualTo(first.id());
        assertThat(first.status()).isEqualTo("DRAFT");
        assertThat(new XeroClient.InvoiceDraft(
                                "c1",
                                draft.date(),
                                draft.dueDate(),
                                "NZD",
                                Optional.empty(),
                                Optional.empty(),
                                "Exclusive",
                                true,
                                draft.lines())
                        .status())
                .isEqualTo("AUTHORISED");
        assertThat(first.total()).isEqualByComparingTo("115.00");
        client.changeInvoiceStatus("t", "o", first.id(), "AUTHORISED");
        XeroClient.PaymentDraft part = new XeroClient.PaymentDraft(
                first.id(), "local-bank", draft.date(), new java.math.BigDecimal("50.00"), Optional.empty());
        client.recordPayment("t", "o", part, "pay-1");
        client.recordPayment("t", "o", part, "pay-1");
        XeroInvoice half = client.getInvoices("t", "o", List.of(first.id())).get(0);
        assertThat(half.status()).isEqualTo("AUTHORISED");
        assertThat(half.amountDue()).isEqualByComparingTo("65.00");
        assertThat(half.withPayment(half.amountDue()).status()).isEqualTo("PAID");
        assertThat(half.withStatus("VOIDED").amountDue()).isZero();
    }

    @Test
    void retryAfterIsANumberOfSecondsAndAnythingElseIsIgnored() {
        assertThat(RealXeroClient.retryAfter("24")).contains(Duration.ofSeconds(24));
        assertThat(RealXeroClient.retryAfter(" 3600 ")).contains(Duration.ofHours(1));
        assertThat(RealXeroClient.retryAfter(null)).isEmpty();
        assertThat(RealXeroClient.retryAfter("Wed, 10 Dec 2025 12:42:55 GMT")).isEmpty();
        assertThat(RealXeroClient.retryAfter("-5")).isEmpty();
    }

    @Test
    void ifModifiedSinceIsAUtcTimestampToTheSecond() {
        assertThat(RealXeroClient.modifiedSince(Instant.parse("2026-12-25T01:55:07.999Z")))
                .isEqualTo("2026-12-25T01:55:07");
    }
}
