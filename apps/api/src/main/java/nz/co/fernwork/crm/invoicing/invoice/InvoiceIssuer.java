package nz.co.fernwork.crm.invoicing.invoice;

import java.util.Optional;
import nz.co.fernwork.crm.settings.spi.InvoiceLetterheadService.InvoiceLetterhead;

/**
 * The business as printed on an invoice (invoices.issuer). It is copied when the invoice is approved, so the
 * document stays what the customer got when the company profile changes later.
 */
record InvoiceIssuer(
        String name,
        Optional<String> legalName,
        Optional<String> nzbn,
        boolean gstRegistered,
        Optional<String> gstNumber,
        Optional<String> address,
        Optional<String> phone,
        Optional<String> email,
        Optional<String> website,
        Optional<String> bankAccount,
        Optional<String> note,
        String currency) {

    /** Values that are missing in the stored JSON are empty. */
    InvoiceIssuer {
        legalName = orEmpty(legalName);
        nzbn = orEmpty(nzbn);
        gstNumber = orEmpty(gstNumber);
        address = orEmpty(address);
        phone = orEmpty(phone);
        email = orEmpty(email);
        website = orEmpty(website);
        bankAccount = orEmpty(bankAccount);
        note = orEmpty(note);
    }

    private static Optional<String> orEmpty(Optional<String> value) {
        return value == null ? Optional.empty() : value;
    }

    static InvoiceIssuer of(InvoiceLetterhead business) {
        return new InvoiceIssuer(
                business.name(),
                business.legalName(),
                business.nzbn(),
                business.gstRegistered(),
                business.gstNumber(),
                business.address(),
                business.phone(),
                business.email(),
                business.website(),
                business.bankAccount(),
                business.note(),
                business.currency());
    }
}
