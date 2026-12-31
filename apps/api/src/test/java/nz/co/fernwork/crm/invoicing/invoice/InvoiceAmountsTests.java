package nz.co.fernwork.crm.invoicing.invoice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import nz.co.fernwork.crm.shared.web.CrmException;
import org.junit.jupiter.api.Test;

class InvoiceAmountsTests {

    static InvoiceLine line(String quantity, String unitPrice, String discount, String taxRate) {
        return new InvoiceLine(
                Optional.empty(),
                "Work",
                new BigDecimal(quantity),
                new BigDecimal(unitPrice),
                new BigDecimal(discount),
                Optional.of("200"),
                Optional.of("OUTPUT2"),
                new BigDecimal(taxRate),
                List.of());
    }

    @Test
    void gstIsRoundedForEachLineLikeXeroDoes() {
        // The example of Xero's rounding guide: one line of 76.30 would give 11.45
        InvoiceAmounts amounts = InvoiceAmounts.of(
                List.of(line("1", "25.06", "0", "15"), line("1", "25.61", "0", "15"), line("1", "25.63", "0", "15")),
                InvoiceTaxMode.EXCLUSIVE);

        assertThat(amounts.subtotal()).isEqualByComparingTo("76.30");
        assertThat(amounts.gst()).isEqualByComparingTo("11.44");
        assertThat(amounts.total()).isEqualByComparingTo("87.74");
    }

    @Test
    void theDiscountIsTakenOffBeforeGst() {
        InvoiceAmounts amounts = InvoiceAmounts.of(List.of(line("10", "100.00", "20", "15")), InvoiceTaxMode.EXCLUSIVE);

        assertThat(amounts.lines().get(0).amount()).isEqualByComparingTo("800.00");
        assertThat(amounts.gst()).isEqualByComparingTo("120.00");
    }

    @Test
    void inclusiveAmountsHoldTheGstAndNoTaxHasNone() {
        InvoiceAmounts inclusive = InvoiceAmounts.of(List.of(line("1", "115.00", "0", "15")), InvoiceTaxMode.INCLUSIVE);
        assertThat(inclusive.subtotal()).isEqualByComparingTo("100.00");
        assertThat(inclusive.gst()).isEqualByComparingTo("15.00");
        assertThat(inclusive.total()).isEqualByComparingTo("115.00");

        InvoiceAmounts noTax = InvoiceAmounts.of(List.of(line("1", "115.00", "0", "15")), InvoiceTaxMode.NO_TAX);
        assertThat(noTax.gst()).isEqualByComparingTo("0");
        assertThat(noTax.total()).isEqualByComparingTo("115.00");
    }

    @Test
    void anInvoiceMustComeToMoreThanZero() {
        assertThatThrownBy(() -> InvoiceAmounts.of(
                        List.of(line("1", "50.00", "0", "15"), line("1", "-50.00", "0", "15")),
                        InvoiceTaxMode.EXCLUSIVE))
                .isInstanceOf(CrmException.class);
    }

    @Test
    void theShareOfTheQuoteCanBeMoreThanAll() {
        InvoiceAmounts amounts = InvoiceAmounts.of(List.of(line("1", "1200.00", "0", "15")), InvoiceTaxMode.EXCLUSIVE);

        assertThat(amounts.shareOf(new BigDecimal("1000.00"))).isEqualByComparingTo("120");
        assertThat(amounts.shareOf(BigDecimal.ZERO)).isEqualByComparingTo("100");
    }
}
