package nz.co.fernwork.crm.invoicing.invoice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.invoicing.invoice.InvoiceAmounts.LineAmount;
import nz.co.fernwork.crm.invoicing.provider.XeroClient.XeroInvoice;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.junit.jupiter.api.Test;

class InvoiceTests {

    private static final Instant NOW = Instant.parse("2026-12-22T00:00:00Z");
    private static final LocalDate TODAY = LocalDate.parse("2026-12-22");

    private static Invoice waiting() {
        InvoiceAmounts amounts = new InvoiceAmounts(
                new BigDecimal("100.00"),
                new BigDecimal("15.00"),
                new BigDecimal("115.00"),
                List.of(new LineAmount(new BigDecimal("100.00"), new BigDecimal("15.00"))));
        return Invoice.creating(
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                new BigDecimal("100"),
                new InvoiceContent(Optional.empty(), Optional.empty(), InvoiceTaxMode.EXCLUSIVE, false, List.of()),
                TODAY,
                TODAY.plusDays(20),
                new BigDecimal("0.1500"),
                amounts,
                "[]",
                "{}",
                UUID.randomUUID(),
                Optional.empty());
    }

    private static XeroInvoice xero(String status, String dueDate, String amountDue, String amountPaid) {
        return new XeroInvoice(
                "xero-1",
                Optional.of("INV-0001"),
                status,
                LocalDate.parse(dueDate),
                new BigDecimal("100.00"),
                new BigDecimal("15.00"),
                new BigDecimal("115.00"),
                new BigDecimal(amountDue),
                new BigDecimal(amountPaid));
    }

    @Test
    void aNewInvoiceWaitsForXeroWithTheCrmsAmounts() {
        Invoice invoice = waiting();

        assertThat(invoice.getStatus()).isEqualTo(InvoiceStatus.CREATING);
        assertThat(invoice.getTotal()).isEqualByComparingTo("115.00");
        assertThat(invoice.getAmountDue()).isEqualByComparingTo("115.00");
        assertThat(invoice.getAmountPaid()).isEqualByComparingTo("0");
        assertThat(invoice.getSourceInvoiceId()).isEmpty();
    }

    @Test
    void whenXeroAcceptsItXerosWordsReplaceTheCrmsCalculation() {
        Invoice invoice = waiting();

        invoice.markCreated(xero("DRAFT", "2027-01-11", "115.00", "0.00"), NOW, TODAY);

        assertThat(invoice.getStatus()).isEqualTo(InvoiceStatus.DRAFT);
        assertThat(invoice.getSourceInvoiceId()).contains("xero-1");
        assertThat(invoice.xeroInvoiceId()).contains("xero-1");
        assertThat(invoice.getInvoiceNumber()).contains("INV-0001");
        assertThat(invoice.getDueDate()).isEqualTo(LocalDate.parse("2027-01-11"));
        assertThat(invoice.getLastSyncedAt()).contains(NOW);
    }

    @Test
    void anInvoiceKeptInTheCrmHasNoIdToAskXeroWith() {
        Invoice invoice = waiting().keptInCrm();

        invoice.markCreated(xero("DRAFT", "2027-01-11", "115.00", "0.00"), NOW, TODAY);

        assertThat(invoice.getSourceInvoiceId()).isEmpty();
        assertThat(invoice.xeroInvoiceId()).isEmpty();
    }

    @Test
    void onlyAWaitingInvoiceFailsAndOnlyAFailedOneCanBeTriedAgain() {
        Invoice invoice = waiting();

        invoice.markFailed("REJECTED");
        assertThat(invoice.getStatus()).isEqualTo(InvoiceStatus.FAILED);
        assertThat(invoice.getErrorCode()).contains("REJECTED");

        invoice.retry();
        assertThat(invoice.getStatus()).isEqualTo(InvoiceStatus.CREATING);
        assertThat(invoice.getErrorCode()).isEmpty();

        assertThatThrownBy(invoice::retry)
                .isInstanceOfSatisfying(
                        CrmException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.CONFLICT));
    }

    @Test
    void aMadeInvoiceDoesNotFailLater() {
        Invoice invoice = waiting();
        invoice.markCreated(xero("DRAFT", "2027-01-11", "115.00", "0.00"), NOW, TODAY);

        invoice.markFailed("UNAVAILABLE");

        assertThat(invoice.getStatus()).isEqualTo(InvoiceStatus.DRAFT);
    }

    @Test
    void anAuthorisedInvoicePastItsDueDateWithMoneyOwedIsOverdue() {
        Invoice invoice = waiting();
        invoice.markCreated(xero("AUTHORISED", "2026-12-21", "115.00", "0.00"), NOW, TODAY);

        assertThat(invoice.overdue(TODAY)).isTrue();
        assertThat(invoice.overdueNoticeDue(TODAY)).isTrue();
        assertThat(invoice.overdue(LocalDate.parse("2026-12-21"))).isFalse();
    }

    @Test
    void draftsPaidAndSettledInvoicesAreNeverOverdue() {
        Invoice draft = waiting();
        draft.markCreated(xero("DRAFT", "2026-12-01", "115.00", "0.00"), NOW, TODAY);
        Invoice paid = waiting();
        paid.markCreated(xero("PAID", "2026-12-01", "0.00", "115.00"), NOW, TODAY);
        Invoice settled = waiting();
        settled.markCreated(xero("AUTHORISED", "2026-12-01", "0.00", "115.00"), NOW, TODAY);

        assertThat(draft.overdue(TODAY)).isFalse();
        assertThat(paid.overdue(TODAY)).isFalse();
        assertThat(settled.overdue(TODAY)).isFalse();
    }

    @Test
    void theOverdueNoticeIsSentOnceAndAllowedAgainWhenTheDueDateMovesOn() {
        Invoice invoice = waiting();
        invoice.markCreated(xero("AUTHORISED", "2026-12-21", "115.00", "0.00"), NOW, TODAY);
        invoice.markOverdueNotified(NOW);
        assertThat(invoice.overdueNoticeDue(TODAY)).isFalse();

        // The business moves the due date into the future in Xero
        invoice.applyFromXero(xero("AUTHORISED", "2027-01-30", "115.00", "0.00"), NOW, TODAY);
        assertThat(invoice.overdue(TODAY)).isFalse();

        // ... and it is late again later
        LocalDate later = LocalDate.parse("2027-02-02");
        assertThat(invoice.overdueNoticeDue(later)).isTrue();
    }

    @Test
    void theOwnerIsToldOnceWhenTheCustomerHasPaidInFull() {
        Invoice invoice = waiting();
        invoice.markCreated(xero("AUTHORISED", "2027-01-11", "115.00", "0.00"), NOW, TODAY);

        assertThat(invoice.applyFromXero(xero("AUTHORISED", "2027-01-11", "65.00", "50.00"), NOW, TODAY))
                .isFalse();
        assertThat(invoice.applyFromXero(xero("PAID", "2027-01-11", "0.00", "115.00"), NOW, TODAY))
                .isTrue();
        assertThat(invoice.applyFromXero(xero("PAID", "2027-01-11", "0.00", "115.00"), NOW, TODAY))
                .isFalse();

        Invoice credited = waiting();
        credited.markCreated(xero("AUTHORISED", "2027-01-11", "115.00", "0.00"), NOW, TODAY);
        assertThat(credited.applyFromXero(xero("PAID", "2027-01-11", "0.00", "0.00"), NOW, TODAY))
                .isFalse();
    }

    @Test
    void onlyTheChangesXeroAllowsAreAllowed() {
        assertThat(InvoiceStatus.DRAFT.mayBecome(InvoiceStatus.AUTHORISED)).isTrue();
        assertThat(InvoiceStatus.SUBMITTED.mayBecome(InvoiceStatus.DRAFT)).isTrue();
        assertThat(InvoiceStatus.AUTHORISED.mayBecome(InvoiceStatus.VOIDED)).isTrue();
        // An approved invoice cannot go back or be deleted, and nobody chooses Paid
        assertThat(InvoiceStatus.AUTHORISED.mayBecome(InvoiceStatus.DRAFT)).isFalse();
        assertThat(InvoiceStatus.AUTHORISED.mayBecome(InvoiceStatus.DELETED)).isFalse();
        assertThat(InvoiceStatus.AUTHORISED.mayBecome(InvoiceStatus.PAID)).isFalse();
        assertThat(InvoiceStatus.PAID.mayBecome(InvoiceStatus.VOIDED)).isFalse();
    }

    @Test
    void oneChangeAtATimeUntilItEndsOrWasCutOff() {
        Invoice invoice = waiting();
        invoice.startChange(NOW);
        assertThatThrownBy(() -> invoice.startChange(NOW.plusSeconds(60))).isInstanceOf(CrmException.class);
        invoice.startChange(NOW.plusSeconds(181));
        invoice.endChange();
        invoice.startChange(NOW.plusSeconds(182));
    }

    @Test
    void anAnswerXeroGaveBeforeAChangeIsOldNews() {
        Invoice invoice = waiting();
        invoice.markCreated(xero("AUTHORISED", "2027-01-11", "115.00", "0.00"), NOW, TODAY);

        assertThat(invoice.syncedAfter(NOW.minusSeconds(5))).isTrue();
        assertThat(invoice.syncedAfter(NOW)).isFalse();
    }

    @Test
    void aStatusThisVersionDoesNotKnowIsLeftAlone() {
        Invoice invoice = waiting();
        invoice.markCreated(xero("DRAFT", "2027-01-11", "115.00", "0.00"), NOW, TODAY);

        invoice.applyFromXero(xero("SOMETHING_NEW", "2027-01-11", "115.00", "0.00"), NOW, TODAY);

        assertThat(invoice.getStatus()).isEqualTo(InvoiceStatus.DRAFT);
    }
}
