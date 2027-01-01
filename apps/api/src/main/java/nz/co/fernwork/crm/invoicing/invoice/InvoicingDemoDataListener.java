package nz.co.fernwork.crm.invoicing.invoice;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.invoicing.invoice.dto.CreateInvoiceRequest;
import nz.co.fernwork.crm.invoicing.invoice.dto.CreateInvoiceRequest.InvoiceLineRequest;
import nz.co.fernwork.crm.invoicing.invoice.dto.InvoiceResponse;
import nz.co.fernwork.crm.invoicing.invoice.dto.RecordInvoicePaymentRequest;
import nz.co.fernwork.crm.sales.spi.ProjectQuoteService;
import nz.co.fernwork.crm.tenancy.spi.DemoData;
import nz.co.fernwork.crm.tenancy.spi.DemoDataListener;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Invoices made in the CRM for the first won projects of the demo business (docs/adr/0024): paid, overdue, part paid,
 * a draft and a new one, so the invoice list and the home figures have something to show. The demo never connects
 * Xero.
 */
@Component
@Order(50)
class InvoicingDemoDataListener implements DemoDataListener {

    /** One invoice: the share of the quote, when it was issued and is due, whether approved, and how much is paid. */
    private record Plan(String line, int percent, int issuedDaysAgo, int dueInDays, boolean approve, int paidPercent) {}

    private static final List<Plan> PLANS = List.of(
            new Plan("Deposit (30%)", 30, 30, -10, true, 100),
            new Plan("Final payment", 100, 28, -8, true, 100),
            new Plan("Progress payment (50%)", 50, 25, -5, true, 0),
            new Plan("Deposit (30%)", 30, 3, 17, true, 40),
            new Plan("Deposit (30%)", 30, 0, 20, false, 0),
            new Plan("Progress payment (40%)", 40, 0, 20, true, 0));

    private final InvoiceService invoiceService;
    private final InvoiceActionService invoiceActionService;
    private final ProjectQuoteService projectQuoteService;

    InvoicingDemoDataListener(
            InvoiceService invoiceService,
            InvoiceActionService invoiceActionService,
            ProjectQuoteService projectQuoteService) {
        this.invoiceService = invoiceService;
        this.invoiceActionService = invoiceActionService;
        this.projectQuoteService = projectQuoteService;
    }

    @Override
    public void makeDemoData(DemoData data) {
        List<UUID> projects = data.ids(DemoData.WON_PROJECT);
        List<UUID> quotes = data.ids(DemoData.WON_QUOTE);
        for (int i = 0; i < Math.min(PLANS.size(), projects.size()); i++) {
            invoice(data, projects.get(i), quotes.get(i), PLANS.get(i));
        }
    }

    private void invoice(DemoData data, UUID projectId, UUID quoteId, Plan plan) {
        BigDecimal subtotal =
                projectQuoteService.find(projectId, quoteId).orElseThrow().subtotal();
        BigDecimal share = subtotal.multiply(BigDecimal.valueOf(plan.percent()))
                .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        InvoiceResponse invoice = invoiceService.create(new CreateInvoiceRequest(
                InvoiceSource.CRM,
                UUID.randomUUID(),
                projectId,
                quoteId,
                data.day(-plan.issuedDaysAgo()),
                data.day(plan.dueInDays()),
                Optional.empty(),
                Optional.empty(),
                InvoiceTaxMode.EXCLUSIVE,
                plan.approve(),
                List.of(new InvoiceLineRequest(
                        Optional.empty(),
                        plan.line(),
                        BigDecimal.ONE,
                        share,
                        Optional.empty(),
                        Optional.empty(),
                        Optional.empty(),
                        List.of()))));
        if (plan.paidPercent() == 0) {
            return;
        }
        BigDecimal paid = invoice.amountDue()
                .multiply(BigDecimal.valueOf(plan.paidPercent()))
                .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        invoiceActionService.recordPayment(
                invoice.id(),
                new RecordInvoicePaymentRequest(
                        UUID.randomUUID(),
                        Optional.empty(),
                        data.day(Math.min(-1, plan.dueInDays() + 3)),
                        paid,
                        invoice.amountDue(),
                        Optional.of("Bank transfer")));
    }
}
