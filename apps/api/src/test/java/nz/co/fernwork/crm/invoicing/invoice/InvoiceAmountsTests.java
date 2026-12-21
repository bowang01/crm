package nz.co.fernwork.crm.invoicing.invoice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.List;
import nz.co.fernwork.crm.invoicing.invoice.InvoiceAmounts.InvoiceLine;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.junit.jupiter.api.Test;

class InvoiceAmountsTests {

    private static final BigDecimal RATE = new BigDecimal("0.1500");
    private static final List<InvoiceLine> LINES = List.of(
            new InvoiceLine("Deck boards", new BigDecimal("2.000"), new BigDecimal("500.00")),
            new InvoiceLine("Labour", new BigDecimal("1.000"), new BigDecimal("333.33")));

    private static InvoiceAmounts of(String share) {
        // Quote: 1333.33 excluding GST, 200.00 GST (rounded half-up), 1533.33 in all
        return InvoiceAmounts.of(
                new BigDecimal("1333.33"),
                new BigDecimal("200.00"),
                new BigDecimal("1533.33"),
                RATE,
                LINES,
                new BigDecimal(share),
                "Q-0007",
                "Deck");
    }

    @Test
    void theWholeQuoteKeepsItsLinesAndAmounts() {
        InvoiceAmounts amounts = of("100");

        assertThat(amounts.subtotal()).isEqualByComparingTo("1333.33");
        assertThat(amounts.gst()).isEqualByComparingTo("200.00");
        assertThat(amounts.total()).isEqualByComparingTo("1533.33");
        assertThat(amounts.lines()).isEqualTo(LINES);
    }

    @Test
    void aShareIsOneLineWithGstOnTheRoundedSubtotal() {
        InvoiceAmounts amounts = of("40");

        // 1333.33 x 40% = 533.332 -> 533.33; GST 79.9995 -> 80.00
        assertThat(amounts.subtotal()).isEqualByComparingTo("533.33");
        assertThat(amounts.gst()).isEqualByComparingTo("80.00");
        assertThat(amounts.total()).isEqualByComparingTo("613.33");
        assertThat(amounts.lines()).hasSize(1);
        assertThat(amounts.lines().get(0).description()).isEqualTo("40% of quote Q-0007: Deck");
        assertThat(amounts.lines().get(0).unitPrice()).isEqualByComparingTo("533.33");
        assertThat(amounts.lines().get(0).quantity()).isEqualByComparingTo("1");
    }

    @Test
    void aShareThatIsNotAWholeNumberIsShownWithoutTrailingZeros() {
        assertThat(of("12.50").lines().get(0).description()).startsWith("12.5% of quote");
    }

    @Test
    void aBusinessWithoutGstChargesNone() {
        InvoiceAmounts amounts = InvoiceAmounts.of(
                new BigDecimal("1000.00"),
                BigDecimal.ZERO,
                new BigDecimal("1000.00"),
                BigDecimal.ZERO,
                LINES,
                new BigDecimal("50"),
                "Q-1",
                "Job");

        assertThat(amounts.gst()).isEqualByComparingTo("0.00");
        assertThat(amounts.total()).isEqualByComparingTo("500.00");
    }

    @Test
    void theShareMustBeAboveZeroAndAtMost100() {
        for (String share : List.of("0", "-5", "100.01", "250")) {
            assertThatThrownBy(() -> of(share))
                    .isInstanceOfSatisfying(
                            CrmException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.VALIDATION_FAILED));
        }
    }

    @Test
    void aShareSoSmallNothingIsLeftIsRefused() {
        assertThatThrownBy(() -> InvoiceAmounts.of(
                        new BigDecimal("10.00"),
                        new BigDecimal("1.50"),
                        new BigDecimal("11.50"),
                        RATE,
                        LINES,
                        new BigDecimal("0.01"),
                        "Q-1",
                        "Tiny"))
                .isInstanceOf(CrmException.class);
    }

    @Test
    void aLongTitleDoesNotMakeALineLongerThanXeroAccepts() {
        InvoiceAmounts amounts = InvoiceAmounts.of(
                new BigDecimal("1000.00"),
                new BigDecimal("150.00"),
                new BigDecimal("1150.00"),
                RATE,
                LINES,
                new BigDecimal("50"),
                "Q-1",
                "x".repeat(900));

        assertThat(amounts.lines().get(0).description()).hasSize(500);
    }
}
