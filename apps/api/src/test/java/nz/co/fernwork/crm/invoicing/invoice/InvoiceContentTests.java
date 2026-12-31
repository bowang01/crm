package nz.co.fernwork.crm.invoicing.invoice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.invoicing.invoice.InvoiceLine.LineTracking;
import nz.co.fernwork.crm.invoicing.invoice.dto.CreateInvoiceRequest;
import nz.co.fernwork.crm.invoicing.invoice.dto.CreateInvoiceRequest.InvoiceLineRequest;
import nz.co.fernwork.crm.invoicing.invoice.dto.CreateInvoiceRequest.InvoiceTrackingRequest;
import nz.co.fernwork.crm.invoicing.provider.LocalXeroClient;
import nz.co.fernwork.crm.invoicing.provider.XeroInvoiceSettings;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class InvoiceContentTests {

    private static final Optional<XeroInvoiceSettings> SETTINGS =
            Optional.of(new LocalXeroClient().getInvoiceSettings("t", "o"));
    private static final BigDecimal GST = new BigDecimal("0.1500");
    private static final LocalDate ISSUED = LocalDate.parse("2026-12-24");

    private static InvoiceLineRequest line(String account, String taxType, List<InvoiceTrackingRequest> tracking) {
        return new InvoiceLineRequest(
                Optional.empty(),
                " Work ",
                BigDecimal.ONE,
                new BigDecimal("100.00"),
                Optional.empty(),
                Optional.ofNullable(account),
                Optional.ofNullable(taxType),
                tracking);
    }

    private static InvoiceContent of(
            InvoiceLineRequest line, InvoiceTaxMode mode, LocalDate due, Optional<XeroInvoiceSettings> settings) {
        CreateInvoiceRequest request = new CreateInvoiceRequest(
                InvoiceSource.XERO,
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                ISSUED,
                due,
                Optional.of(" "),
                Optional.empty(),
                mode,
                false,
                List.of(line));
        return InvoiceContent.of(request, settings, "200", GST);
    }

    private static InvoiceContent of(InvoiceLineRequest line) {
        return of(line, InvoiceTaxMode.EXCLUSIVE, ISSUED, SETTINGS);
    }

    private static void refused(Runnable work) {
        assertThatThrownBy(work::run)
                .isInstanceOfSatisfying(
                        CrmException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.VALIDATION_FAILED));
    }

    @Test
    void aLineWithoutChoicesGetsTheDefaultAccountAndTheGstOfTheQuoteAlsoWithoutXerosLists() {
        InvoiceContent content = of(line(null, null, List.of()), InvoiceTaxMode.EXCLUSIVE, ISSUED, Optional.empty());

        InvoiceLine line = content.lines().get(0);
        assertThat(line.description()).isEqualTo("Work");
        // The job fills in the default account, so a corrected one is used when the invoice is tried again
        assertThat(line.accountCode()).isEmpty();
        assertThat(line.withDefaults("201", GST, InvoiceTaxMode.EXCLUSIVE).accountCode())
                .contains("201");
        assertThat(line.taxType()).contains("OUTPUT2");
        assertThat(line.taxRate()).isEqualByComparingTo("15");
        assertThat(content.reference()).isEmpty();
    }

    @Test
    void valuesXeroDoesNotHaveAreRefused() {
        refused(() -> of(line("999", null, List.of())));
        refused(() -> of(line(null, "MOON", List.of())));
        refused(() -> of(line(null, null, List.of(new InvoiceTrackingRequest("local-region", "gone")))));
        refused(() -> of(line("260", null, List.of()), InvoiceTaxMode.EXCLUSIVE, ISSUED, Optional.empty()));
        refused(() -> of(line(null, null, List.of()), InvoiceTaxMode.EXCLUSIVE, ISSUED.minusDays(1), SETTINGS));
    }

    @Test
    void noTaxLeavesTheTaxRateOut() {
        InvoiceLine line = of(line(null, "OUTPUT2", List.of()), InvoiceTaxMode.NO_TAX, ISSUED, SETTINGS)
                .lines()
                .get(0);

        assertThat(line.taxType()).isEmpty();
        assertThat(line.taxRate()).isEqualByComparingTo("0");
    }

    @Test
    void linesAreReadBackAsStoredAndOldLinesGetEmptyFields() {
        JsonMapper json = JsonMapper.builder().build();
        List<InvoiceLine> lines = of(line(
                        "260", null, List.of(new InvoiceTrackingRequest("local-region", "local-north"))))
                .lines();
        assertThat(lines.get(0).tracking())
                .containsExactly(new LineTracking("local-region", "Region", "local-north", "North"));

        assertThat(json.readValue(json.writeValueAsString(lines), InvoiceLine[].class))
                .containsExactlyElementsOf(lines);

        InvoiceLine old = json.readValue(
                        "[{\"description\": \"Deck\", \"quantity\": \"2.000\", \"unitPrice\": \"5.00\"}]",
                        InvoiceLine[].class)[0];
        assertThat(old.quantity()).isEqualByComparingTo("2");
        assertThat(old.accountCode()).isEmpty();
        assertThat(old.discountPercent()).isEqualByComparingTo("0");
        assertThat(old.tracking()).isEmpty();
        InvoiceLine filled = old.withDefaults("200", GST, InvoiceTaxMode.EXCLUSIVE);
        assertThat(filled.taxType()).contains("OUTPUT2");
        assertThat(filled.taxRate()).isEqualByComparingTo("15");
    }
}
