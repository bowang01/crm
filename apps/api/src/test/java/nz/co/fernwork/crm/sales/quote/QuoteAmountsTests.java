package nz.co.fernwork.crm.sales.quote;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigDecimal;
import java.util.List;
import nz.co.fernwork.crm.sales.quote.QuoteAmounts.Line;
import org.junit.jupiter.api.Test;

class QuoteAmountsTests {

    @Test
    void roundsEachLineBeforeCalculatingGst() {
        QuoteAmounts amounts =
                QuoteAmounts.calculate(List.of(line("1.005", "10.01"), line("2", "5.00")), QuoteAmounts.gstRate(true));

        assertEquals(List.of(new BigDecimal("10.06"), new BigDecimal("10.00")), amounts.lineTotals());
        assertEquals(new BigDecimal("20.06"), amounts.subtotal());
        assertEquals(new BigDecimal("3.01"), amounts.gst());
        assertEquals(new BigDecimal("23.07"), amounts.total());
    }

    @Test
    void unregisteredBusinessHasNoGst() {
        QuoteAmounts amounts = QuoteAmounts.calculate(List.of(line("3.350", "0.30")), QuoteAmounts.gstRate(false));

        assertEquals(new BigDecimal("1.01"), amounts.subtotal());
        assertEquals(new BigDecimal("0.00"), amounts.gst());
        assertEquals(new BigDecimal("1.01"), amounts.total());
    }

    private static Line line(String quantity, String price) {
        return new Line(new BigDecimal(quantity), new BigDecimal(price));
    }
}
