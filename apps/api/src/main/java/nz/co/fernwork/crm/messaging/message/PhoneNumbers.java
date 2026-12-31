package nz.co.fernwork.crm.messaging.message;

import java.util.Optional;

/** Turns a phone number as people write it into international form (+64...), for SMS. */
final class PhoneNumbers {

    private PhoneNumbers() {}

    /**
     * New Zealand numbers may start with 0 (021 123 4567), 64 or +64; other countries need +, or 00 first.
     * Empty when the digits cannot be a number (8 to 15 digits after the country code).
     */
    static Optional<String> toInternational(String text) {
        String trimmed = text.strip();
        boolean plus = trimmed.startsWith("+");
        String digits = trimmed.replaceAll("\\D", "");
        String international;
        if (plus) {
            international = digits;
        } else if (digits.startsWith("00")) {
            international = digits.substring(2);
        } else if (digits.startsWith("0")) {
            international = "64" + digits.substring(1);
        } else if (digits.startsWith("64")) {
            international = digits;
        } else {
            return Optional.empty();
        }
        if (international.length() < 9 || international.length() > 15 || international.startsWith("0")) {
            return Optional.empty();
        }
        return Optional.of("+" + international);
    }
}
