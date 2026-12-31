package nz.co.fernwork.crm.delivery.review;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.junit.jupiter.api.Test;

class ReviewTests {

    private static final Instant NOW = Instant.parse("2026-12-22T01:00:00Z");

    private static Review asked() {
        return Review.ask(
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), Optional.empty(), Optional.empty(), NOW);
    }

    @Test
    void aNewRequestIsWaitingForTheCustomer() {
        Review review = asked();

        assertEquals(ReviewStatus.ASKED, review.status());
        assertEquals(43, review.getToken().length());
        assertTrue(review.getRating().isEmpty());
    }

    @Test
    void theCustomerAnswersWithStarsAndAComment() {
        Review review = asked();

        review.answer(4, Optional.of("Tidy work"), NOW.plusSeconds(60));

        assertEquals(ReviewStatus.ANSWERED, review.status());
        assertEquals(Optional.of(4), review.getRating());
        assertEquals(Optional.of("Tidy work"), review.getComment());
    }

    @Test
    void starsAreFromOneToFive() {
        Review review = asked();

        assertThrows(CrmException.class, () -> review.answer(0, Optional.empty(), NOW));
        assertThrows(CrmException.class, () -> review.answer(6, Optional.empty(), NOW));
        assertFalse(review.isAnswered());
    }

    @Test
    void anAnswerIsFinal() {
        Review review = asked();
        review.answer(5, Optional.empty(), NOW);

        CrmException e = assertThrows(CrmException.class, () -> review.answer(1, Optional.of("Changed my mind"), NOW));

        assertEquals(ErrorCode.CONFLICT, e.code());
        assertEquals(Optional.of(5), review.getRating());
    }

    @Test
    void theRequestCanBeSentAgainOnlyAfterADay() {
        Review review = asked();
        UUID member = UUID.randomUUID();

        CrmException tooSoon =
                assertThrows(CrmException.class, () -> review.askAgain(member, NOW.plus(Duration.ofHours(23))));
        review.askAgain(member, NOW.plus(Duration.ofHours(24)));

        assertEquals(ErrorCode.TOO_MANY_REQUESTS, tooSoon.code());
        assertEquals(NOW.plus(Duration.ofHours(24)), review.getRequestedAt());
    }

    @Test
    void anAnsweredReviewIsNotAskedAgain() {
        Review review = asked();
        review.answer(3, Optional.empty(), NOW);

        CrmException e = assertThrows(
                CrmException.class, () -> review.askAgain(UUID.randomUUID(), NOW.plus(Duration.ofDays(2))));

        assertEquals(ErrorCode.CONFLICT, e.code());
    }
}
