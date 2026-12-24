package nz.co.fernwork.crm.invoicing.invoice;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Currency;
import java.util.List;
import java.util.stream.Stream;
import nz.co.fernwork.crm.invoicing.invoice.InvoiceAmounts.LineAmount;
import nz.co.fernwork.crm.sales.spi.ProjectQuoteService;
import nz.co.fernwork.crm.settings.spi.InvoiceLetterheadService;
import nz.co.fernwork.crm.shared.pdf.PdfDocumentWriter;
import org.openpdf.text.Document;
import org.openpdf.text.DocumentException;
import org.openpdf.text.Element;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.openpdf.text.pdf.PdfPCell;
import org.openpdf.text.pdf.PdfPTable;
import org.openpdf.text.pdf.PdfWriter;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Writes an invoice made in the CRM as an A4 PDF with the taxable supply information New Zealand asks for
 * (docs/adr/0014). An issued invoice is written from what was copied when it was approved, so it is always the same.
 */
@Component
class InvoicePdfWriter extends PdfDocumentWriter {

    private final JsonMapper jsonMapper;
    private final InvoiceLetterheadService invoiceLetterheadService;
    private final ProjectQuoteService projectQuoteService;

    InvoicePdfWriter(
            JsonMapper jsonMapper,
            InvoiceLetterheadService invoiceLetterheadService,
            ProjectQuoteService projectQuoteService) {
        this.projectQuoteService = projectQuoteService;
        this.jsonMapper = jsonMapper;
        this.invoiceLetterheadService = invoiceLetterheadService;
    }

    String fileName(Invoice invoice) {
        return invoice.getInvoiceNumber()
                // The prefix may hold a slash
                .map(number -> "Invoice " + number.replace('/', '-') + ".pdf")
                .orElse("Draft invoice.pdf");
    }

    /** The buyer as copied at approval; a draft shows the customer as it is now, like its approval would copy it. */
    private InvoiceBuyer buyer(Invoice invoice) {
        return invoice.getIssuer().isEmpty() && invoice.getCustomerId().isPresent()
                ? InvoiceBuyer.of(
                        projectQuoteService.contactOf(invoice.getCustomerId().get()))
                : jsonMapper.readValue(invoice.getContact(), InvoiceBuyer.class);
    }

    byte[] write(Invoice invoice) {
        InvoiceIssuer issuer = invoice.getIssuer()
                .map(json -> jsonMapper.readValue(json, InvoiceIssuer.class))
                .orElseGet(() -> InvoiceIssuer.of(invoiceLetterheadService.current()));
        InvoiceBuyer buyer = buyer(invoice);
        List<InvoiceLine> lines = List.of(jsonMapper.readValue(invoice.getLines(), InvoiceLine[].class));
        NumberFormat money = NumberFormat.getCurrencyInstance(LOCALE);
        money.setCurrency(Currency.getInstance(issuer.currency()));

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document(PageSize.A4, 48, 48, 48, 48);
        try {
            PdfWriter writer = PdfWriter.getInstance(document, out);
            document.addTitle(title(invoice, issuer));
            document.addCreator(issuer.name());
            document.open();
            document.add(header(invoice, issuer));
            document.add(recipient(buyer));
            document.add(lines(invoice, lines, money));
            document.add(totals(invoice, money));
            document.add(payment(invoice, issuer));
            issuer.note().ifPresent(note -> addText(document, note, text(9, MUTED), 14));
            document.close();
            writer.close();
        } catch (DocumentException e) {
            throw new IllegalStateException("The invoice PDF could not be written", e);
        }
        return out.toByteArray();
    }

    private static String title(Invoice invoice, InvoiceIssuer issuer) {
        String kind = issuer.gstRegistered() ? "Tax invoice" : "Invoice";
        return invoice.getInvoiceNumber().map(number -> kind + " " + number).orElse("Draft invoice");
    }

    private PdfPTable header(Invoice invoice, InvoiceIssuer issuer) {
        PdfPTable table = table(2, new float[] {58, 42});
        PdfPCell from = cell();
        from.addElement(new Paragraph(issuer.name(), bold(16)));
        List<String> details = new ArrayList<>();
        issuer.legalName().filter(name -> !name.equals(issuer.name())).ifPresent(details::add);
        Stream.of(issuer.address(), issuer.phone(), issuer.email(), issuer.website())
                .forEach(detail -> detail.ifPresent(details::add));
        details.forEach(line -> from.addElement(new Paragraph(line, text(9, MUTED))));
        table.addCell(from);

        PdfPCell what = cell();
        what.addElement(right(new Paragraph(title(invoice, issuer), bold(16))));
        if (invoice.getStatus() == InvoiceStatus.VOIDED) {
            what.addElement(right(new Paragraph("VOID", bold(14))));
        }
        what.addElement(right(new Paragraph("Issued " + DAY.format(invoice.getIssueDate()), text(9))));
        what.addElement(right(new Paragraph("Due " + DAY.format(invoice.getDueDate()), text(9))));
        invoice.getReference()
                .ifPresent(reference -> what.addElement(right(new Paragraph("Reference " + reference, text(9)))));
        issuer.gstNumber()
                .ifPresent(number -> what.addElement(right(new Paragraph("GST number " + number, text(9, MUTED)))));
        issuer.nzbn().ifPresent(number -> what.addElement(right(new Paragraph("NZBN " + number, text(9, MUTED)))));
        table.addCell(what);
        table.setSpacingAfter(24);
        return table;
    }

    private PdfPTable recipient(InvoiceBuyer buyer) {
        PdfPTable table = table(1, new float[] {100});
        PdfPCell cell = cell();
        cell.addElement(new Paragraph("Bill to", text(9, MUTED)));
        cell.addElement(new Paragraph(buyer.name(), bold(11)));
        Stream.of(buyer.address(), buyer.email(), buyer.phone())
                .forEach(detail -> detail.ifPresent(text -> cell.addElement(new Paragraph(text, text(9)))));
        table.addCell(cell);
        table.setSpacingAfter(16);
        return table;
    }

    private PdfPTable lines(Invoice invoice, List<InvoiceLine> lines, NumberFormat money) {
        NumberFormat quantity = NumberFormat.getNumberInstance(LOCALE);
        quantity.setMaximumFractionDigits(4);
        NumberFormat price = (NumberFormat) money.clone();
        price.setMaximumFractionDigits(4);
        boolean gst = invoice.getTaxMode() != InvoiceTaxMode.NO_TAX;
        boolean discount =
                lines.stream().anyMatch(line -> line.discountPercent().signum() > 0);
        List<LineAmount> amounts = InvoiceAmounts.lineAmounts(lines, invoice.getTaxMode());

        List<Float> widths = new ArrayList<>(List.of(44f, 11f, 16f));
        if (discount) {
            widths.add(11f);
        }
        if (gst) {
            widths.add(9f);
        }
        widths.add(18f);
        float[] columns = new float[widths.size()];
        for (int i = 0; i < columns.length; i++) {
            columns[i] = widths.get(i);
        }
        PdfPTable table = table(columns.length, columns);
        table.setHeaderRows(1);
        table.addCell(heading("Description", Element.ALIGN_LEFT));
        table.addCell(heading("Quantity", Element.ALIGN_RIGHT));
        table.addCell(heading("Price", Element.ALIGN_RIGHT));
        if (discount) {
            table.addCell(heading("Discount", Element.ALIGN_RIGHT));
        }
        if (gst) {
            table.addCell(heading("GST", Element.ALIGN_RIGHT));
        }
        table.addCell(heading(
                invoice.getTaxMode() == InvoiceTaxMode.INCLUSIVE ? "Amount incl. GST" : "Amount", Element.ALIGN_RIGHT));
        for (int i = 0; i < lines.size(); i++) {
            InvoiceLine line = lines.get(i);
            table.addCell(row(line.description(), Element.ALIGN_LEFT));
            table.addCell(row(quantity.format(line.quantity()), Element.ALIGN_RIGHT));
            table.addCell(row(price.format(line.unitPrice()), Element.ALIGN_RIGHT));
            if (discount) {
                table.addCell(row(percent(line.discountPercent()), Element.ALIGN_RIGHT));
            }
            if (gst) {
                table.addCell(row(percent(line.taxRate()), Element.ALIGN_RIGHT));
            }
            table.addCell(row(money.format(amounts.get(i).amount()), Element.ALIGN_RIGHT));
        }
        return table;
    }

    private static String percent(BigDecimal value) {
        return value.signum() == 0 ? "-" : value.stripTrailingZeros().toPlainString() + "%";
    }

    private PdfPTable totals(Invoice invoice, NumberFormat money) {
        PdfPTable table = table(2, new float[] {78, 22});
        table.setSpacingBefore(8);
        if (invoice.getTaxMode() == InvoiceTaxMode.NO_TAX) {
            addTotal(table, "Total (no GST charged)", money.format(invoice.getTotal()), true);
        } else {
            addTotal(table, "Total (excl. GST)", money.format(invoice.getSubtotal()), false);
            addTotal(table, "GST", money.format(invoice.getGst()), false);
            addTotal(table, "Total (incl. GST)", money.format(invoice.getTotal()), true);
        }
        table.setSpacingAfter(16);
        return table;
    }

    private PdfPTable payment(Invoice invoice, InvoiceIssuer issuer) {
        PdfPTable table = table(1, new float[] {100});
        PdfPCell cell = cell();
        if (invoice.getStatus() != InvoiceStatus.VOIDED) {
            cell.addElement(new Paragraph("Please pay by " + DAY.format(invoice.getDueDate()), bold(10)));
            issuer.bankAccount()
                    .ifPresent(account -> cell.addElement(new Paragraph("Bank account " + account, text(10))));
            invoice.getInvoiceNumber()
                    .ifPresent(number -> cell.addElement(new Paragraph("Payment reference " + number, text(10))));
        }
        table.addCell(cell);
        return table;
    }
}
