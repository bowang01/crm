package nz.co.fernwork.crm.invoicing.invoice;

import java.util.Optional;
import nz.co.fernwork.crm.sales.spi.ProjectQuoteService.BillingContact;

/** The customer as printed on an invoice made in the CRM (invoices.contact). */
record InvoiceBuyer(String name, Optional<String> email, Optional<String> phone, Optional<String> address) {

    InvoiceBuyer {
        email = email == null ? Optional.empty() : email;
        phone = phone == null ? Optional.empty() : phone;
        address = address == null ? Optional.empty() : address;
    }

    static InvoiceBuyer of(BillingContact contact) {
        return new InvoiceBuyer(contact.name(), contact.email(), contact.phone(), contact.address());
    }

    /** Whether the buyer can be told apart by more than a name, as the law asks above $1,000. */
    boolean identified() {
        return email.isPresent() || phone.isPresent() || address.isPresent();
    }
}
