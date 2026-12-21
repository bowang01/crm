package nz.co.fernwork.crm.messaging.message;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PhoneNumbersTests {

    @Test
    void newZealandNumbersAreWrittenInInternationalForm() {
        assertThat(PhoneNumbers.toInternational("021 123 4567")).contains("+64211234567");
        assertThat(PhoneNumbers.toInternational("(09) 555-0000")).contains("+6495550000");
        assertThat(PhoneNumbers.toInternational("  021-123-4567  ")).contains("+64211234567");
        assertThat(PhoneNumbers.toInternational("64 21 123 4567")).contains("+64211234567");
        assertThat(PhoneNumbers.toInternational("+64 21 123 4567")).contains("+64211234567");
    }

    @Test
    void otherCountriesNeedAPlusOrDoubleZero() {
        assertThat(PhoneNumbers.toInternational("+61 412 345 678")).contains("+61412345678");
        assertThat(PhoneNumbers.toInternational("0061 412 345 678")).contains("+61412345678");
        // Without a plus, 0 or 64 the country is unknown
        assertThat(PhoneNumbers.toInternational("61412345678")).isEmpty();
        assertThat(PhoneNumbers.toInternational("412345678")).isEmpty();
    }

    @Test
    void theLengthIsCheckedAtTheEdges() {
        // 8 digits after the 0 is the shortest accepted (64 + 7 digits = 9 digits)
        assertThat(PhoneNumbers.toInternational("0 3 555 123")).isPresent();
        assertThat(PhoneNumbers.toInternational("03 555 12")).isEmpty();
        // 15 digits is the longest
        assertThat(PhoneNumbers.toInternational("+" + "1".repeat(15))).isPresent();
        assertThat(PhoneNumbers.toInternational("+" + "1".repeat(16))).isEmpty();
    }

    @Test
    void textThatCannotBeANumberIsRefused() {
        for (String text : new String[] {"", "   ", "call me", "abc123", "+", "+0211234567", "00", "0", "12345"}) {
            assertThat(PhoneNumbers.toInternational(text)).as(text).isEmpty();
        }
    }
}
