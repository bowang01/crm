package nz.co.fernwork.crm.sales.quote;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.junit.jupiter.api.Test;

class QuoteOnlineAnswerTests {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 22);
    private static final Instant NOW = Instant.parse("2026-12-22T01:00:00Z");

    private static Quote quote(LocalDate validUntil) {
        QuoteAmounts amounts = QuoteAmounts.calculate(
                List.of(new QuoteAmounts.Line(new BigDecimal("1"), new BigDecimal("100.00"))),
                QuoteAmounts.gstRate(true));
        return Quote.sentForLead(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "Q-1",
                "Deck",
                TODAY,
                validUntil,
                QuoteAmounts.gstRate(true),
                amounts,
                Optional.empty(),
                UUID.randomUUID(),
                Optional.empty());
    }

    @Test
    void everyQuoteGetsItsOwnLinkSecretOfFortyThreeCharacters() {
        Quote first = quote(TODAY.plusDays(30));
        Quote second = quote(TODAY.plusDays(30));

        assertEquals(43, first.getAnswerToken().length());
        assertTrue(first.getAnswerToken().matches("[A-Za-z0-9_-]{43}"));
        assertNotEquals(first.getAnswerToken(), second.getAnswerToken());
    }

    @Test
    void acceptingRecordsNameAndTime() {
        Quote quote = quote(TODAY.plusDays(30));

        quote.acceptOnline("Sam Taylor", TODAY, NOW);

        assertEquals(QuoteStatus.ACCEPTED, quote.getStatus());
    }

    @Test
    void aQuoteCanBeAnsweredUntilItsLastValidDay() {
        Quote quote = quote(TODAY);

        assertTrue(quote.canBeAnswered(TODAY));
        assertFalse(quote.canBeAnswered(TODAY.plusDays(1)));
    }

    @Test
    void anExpiredQuoteCannotBeAccepted() {
        Quote quote = quote(TODAY);

        CrmException e = assertThrows(CrmException.class, () -> quote.acceptOnline("Sam", TODAY.plusDays(1), NOW));

        assertEquals(ErrorCode.CONFLICT, e.code());
        assertEquals(QuoteStatus.SENT, quote.getStatus());
    }

    @Test
    void theCustomerAnswersOnlyOnce() {
        Quote quote = quote(TODAY.plusDays(30));
        quote.declineOnline(Optional.of("Too dear"), TODAY, NOW);

        CrmException e = assertThrows(CrmException.class, () -> quote.acceptOnline("Sam", TODAY, NOW));

        assertEquals(ErrorCode.CONFLICT, e.code());
        assertEquals(QuoteStatus.DECLINED, quote.getStatus());
    }

    @Test
    void puttingTheStatusBackByHandReopensTheLink() {
        Quote quote = quote(TODAY.plusDays(30));
        quote.acceptOnline("Sam", TODAY, NOW);

        quote.changeStatus(QuoteStatus.SENT);

        assertTrue(quote.canBeAnswered(TODAY));
        quote.declineOnline(Optional.empty(), TODAY, NOW);
        assertEquals(QuoteStatus.DECLINED, quote.getStatus());
    }
}
