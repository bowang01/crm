package nz.co.fernwork.crm.calendar.provider;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class CalendarExceptionTests {

    @Test
    void theLogSaysWhichHttpStatusTheServiceAnswered() {
        assertThat(new CalendarException(CalendarException.REJECTED, true, 403).describe())
                .isEqualTo("REJECTED (HTTP 403)");
        assertThat(new CalendarException(CalendarException.REJECTED, true, 403).httpStatus())
                .hasValue(403);
    }

    @Test
    void withoutAnAnswerOnlyTheCodeIsLogged() {
        CalendarException timeout = new CalendarException(CalendarException.UNAVAILABLE, true);

        assertThat(timeout.describe()).isEqualTo("UNAVAILABLE");
        assertThat(timeout.httpStatus()).isEmpty();
    }
}
