package nz.co.fernwork.crm.invoicing.provider;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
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
    void theLocalStandInMakesTheSameInvoiceForTheSameKeyAndAuthorisesItLater() {
        LocalXeroClient client = new LocalXeroClient();
        XeroClient.InvoiceDraft draft = new XeroClient.InvoiceDraft(
                "c1",
                LocalDate.parse("2026-12-22"),
                LocalDate.parse("2027-01-11"),
                "NZD",
                "200",
                "OUTPUT2",
                List.of(new XeroClient.DraftLine(
                        "Work", java.math.BigDecimal.ONE, new java.math.BigDecimal("100.00"))));

        XeroInvoice first = client.createInvoice("t", "o", draft, "key-1");
        XeroInvoice again = client.createInvoice("t", "o", draft, "key-1");

        assertThat(again.id()).isEqualTo(first.id());
        assertThat(first.status()).isEqualTo("DRAFT");
        assertThat(first.total()).isEqualByComparingTo("115.00");
        assertThat(client.getInvoices("t", "o", List.of(first.id())).get(0).status())
                .isEqualTo("AUTHORISED");
    }
}
