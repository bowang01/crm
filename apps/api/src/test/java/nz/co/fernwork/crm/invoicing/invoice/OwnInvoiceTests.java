package nz.co.fernwork.crm.invoicing.invoice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.sales.spi.ProjectQuoteService;
import nz.co.fernwork.crm.settings.spi.InvoiceLetterheadService;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.parser.PdfTextExtractor;
import tools.jackson.databind.json.JsonMapper;

/** Invoices the CRM makes itself, without Xero (docs/adr/0014). */
class OwnInvoiceTests {

    private static final Instant NOW = Instant.parse("2026-12-24T00:00:00Z");
    private static final LocalDate TODAY = LocalDate.parse("2026-12-24");
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final InvoiceBuyer BUYER = new InvoiceBuyer(
            "Aroha Māhina",
            Optional.of("aroha@example.com"),
            Optional.empty(),
            Optional.of("1 Queen Street, Auckland"));
    private static final InvoiceBuyer ONLY_A_NAME =
            new InvoiceBuyer("Aroha", Optional.empty(), Optional.empty(), Optional.empty());

    private static InvoiceIssuer business(boolean registered, Optional<String> gstNumber) {
        return new InvoiceIssuer(
                "ABC Builders",
                Optional.empty(),
                Optional.empty(),
                registered,
                gstNumber,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.of("12-3456-7890123-00"),
                Optional.empty(),
                "NZD");
    }

    private static final InvoiceIssuer REGISTERED = business(true, Optional.of("123-456-789"));

    private static InvoiceContent content(InvoiceTaxMode taxMode, String price) {
        boolean gst = taxMode != InvoiceTaxMode.NO_TAX;
        return new InvoiceContent(
                Optional.of("Q-7"),
                Optional.empty(),
                taxMode,
                false,
                List.of(new InvoiceLine(
                        Optional.empty(),
                        "Deck boards",
                        BigDecimal.ONE,
                        new BigDecimal(price),
                        BigDecimal.ZERO,
                        Optional.empty(),
                        gst ? Optional.of("OUTPUT2") : Optional.empty(),
                        gst ? new BigDecimal("15") : BigDecimal.ZERO,
                        List.of())));
    }

    private static Invoice draft(InvoiceTaxMode taxMode, String price) {
        InvoiceContent content = content(taxMode, price);
        return Invoice.creating(
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        new BigDecimal("100"),
                        content,
                        TODAY,
                        TODAY.plusDays(20),
                        new BigDecimal("0.1500"),
                        InvoiceAmounts.of(content.lines(), taxMode),
                        JSON.writeValueAsString(content.lines()),
                        JSON.writeValueAsString(BUYER),
                        UUID.randomUUID(),
                        Optional.empty())
                .keptInCrm();
    }

    private static Invoice issued() {
        Invoice invoice = draft(InvoiceTaxMode.EXCLUSIVE, "1000");
        invoice.issue("INV-7", JSON.writeValueAsString(REGISTERED), JSON.writeValueAsString(BUYER), NOW);
        return invoice;
    }

    private static void refused(ThrowingCallable action, ErrorCode code) {
        assertThatThrownBy(action)
                .isInstanceOfSatisfying(
                        CrmException.class, e -> assertThat(e.code()).isEqualTo(code));
    }

    @Test
    void aDraftHasNoNumberAndCanBeChangedUntilItIsIssued() {
        Invoice invoice = draft(InvoiceTaxMode.EXCLUSIVE, "1000");
        assertThat(invoice.getStatus()).isEqualTo(InvoiceStatus.DRAFT);
        assertThat(invoice.getInvoiceNumber()).isEmpty();

        InvoiceContent cheaper = content(InvoiceTaxMode.EXCLUSIVE, "200");
        InvoiceAmounts amounts = InvoiceAmounts.of(cheaper.lines(), cheaper.taxMode());
        invoice.changeDraft(cheaper, TODAY, TODAY.plusDays(7), amounts, BigDecimal.TEN, "[]");
        assertThat(invoice.getAmountDue()).isEqualByComparingTo("230");

        invoice.issue("INV-7", "{}", "{}", NOW);
        refused(() -> invoice.changeDraft(cheaper, TODAY, TODAY, amounts, BigDecimal.TEN, "[]"), ErrorCode.CONFLICT);
        refused(() -> invoice.moveTo(InvoiceStatus.DELETED), ErrorCode.CONFLICT);
    }

    @Test
    void anInvoiceIsIssuedOnlyWithWhatTheLawAsksFor() {
        Invoice withGst = draft(InvoiceTaxMode.EXCLUSIVE, "1000");
        withGst.requireIssuable(REGISTERED, BUYER);
        refused(() -> withGst.requireIssuable(business(true, Optional.empty()), BUYER), ErrorCode.INVOICE_GST_DETAILS);
        // No GST from a business that is not registered
        refused(() -> withGst.requireIssuable(business(false, Optional.empty()), BUYER), ErrorCode.INVOICE_GST_DETAILS);
        draft(InvoiceTaxMode.NO_TAX, "1000").requireIssuable(business(false, Optional.empty()), ONLY_A_NAME);
        // Above $1,000 including GST the buyer needs more than a name
        refused(() -> withGst.requireIssuable(REGISTERED, ONLY_A_NAME), ErrorCode.INVOICE_BUYER_DETAILS);
        draft(InvoiceTaxMode.INCLUSIVE, "1000").requireIssuable(REGISTERED, ONLY_A_NAME);
    }

    @Test
    void paymentsPayItOffAndCanBeTakenBack() {
        Invoice invoice = issued();
        assertThat(invoice.receivePayment(new BigDecimal("150.00"), NOW)).isFalse();
        refused(() -> invoice.moveTo(InvoiceStatus.VOIDED), ErrorCode.INVOICE_HAS_PAYMENTS);
        refused(() -> invoice.receivePayment(new BigDecimal("1000.01"), NOW), ErrorCode.CONFLICT);
        assertThat(invoice.receivePayment(new BigDecimal("1000.00"), NOW)).isTrue();
        assertThat(invoice.getStatus()).isEqualTo(InvoiceStatus.PAID);

        invoice.takeBackPayment(new BigDecimal("1000.00"));
        assertThat(invoice.getStatus()).isEqualTo(InvoiceStatus.AUTHORISED);
        assertThat(invoice.getAmountDue()).isEqualByComparingTo("1000.00");
        invoice.takeBackPayment(new BigDecimal("150.00"));
        invoice.moveTo(InvoiceStatus.VOIDED);
        assertThat(invoice.getAmountDue()).isZero();
        assertThat(invoice.keptForRecords()).isTrue();
        assertThat(invoice.sendable()).isFalse();
    }

    @Test
    void thePdfShowsWhatWasCopiedWhenTheInvoiceWasIssued() throws IOException {
        InvoicePdfWriter writer =
                new InvoicePdfWriter(JSON, mock(InvoiceLetterheadService.class), mock(ProjectQuoteService.class));

        try (PdfReader reader = new PdfReader(writer.write(issued()))) {
            assertThat(new PdfTextExtractor(reader).getTextFromPage(1).replaceAll("\\s+", " "))
                    .contains("Tax invoice INV-7", "GST number 123-456-789", "Aroha Māhina", "1 Queen Street")
                    .contains("Deck boards", "$1,000.00", "$150.00", "$1,150.00", "12-3456-7890123-00")
                    .contains("Please pay by 13/01/2027");
        }
        assertThat(writer.fileName(issued())).isEqualTo("Invoice INV-7.pdf");
    }
}
