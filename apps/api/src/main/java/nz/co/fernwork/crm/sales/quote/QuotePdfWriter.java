package nz.co.fernwork.crm.sales.quote;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Currency;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import nz.co.fernwork.crm.sales.quote.dto.QuoteResponse;
import nz.co.fernwork.crm.sales.quote.dto.QuoteResponse.QuoteLineResponse;
import nz.co.fernwork.crm.settings.spi.QuoteLetterheadService.Letterhead;
import org.openpdf.text.Document;
import org.openpdf.text.DocumentException;
import org.openpdf.text.Element;
import org.openpdf.text.Font;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Phrase;
import org.openpdf.text.Rectangle;
import org.openpdf.text.pdf.BaseFont;
import org.openpdf.text.pdf.PdfPCell;
import org.openpdf.text.pdf.PdfPTable;
import org.openpdf.text.pdf.PdfWriter;
import org.springframework.stereotype.Component;

/**
 * Writes a sent quote as an A4 PDF (ADR 0004): the business, the customer, the lines and the totals as sent,
 * the note and the quote terms. Noto Sans is embedded, so macrons print. The texts are English, like the
 * app; amounts and dates use the en-NZ formats.
 */
@Component
class QuotePdfWriter {

    private static final Locale LOCALE = Locale.forLanguageTag("en-NZ");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final Color MUTED = new Color(0x6b, 0x72, 0x80);
    private static final Color RULE = new Color(0xd1, 0xd5, 0xdb);

    private final BaseFont regular;
    private final BaseFont bold;

    QuotePdfWriter() {
        regular = font("fonts/NotoSans-Regular.ttf");
        bold = font("fonts/NotoSans-Bold.ttf");
    }

    /** The PDF of the quote; customerName is empty when the customer was deleted. */
    byte[] write(QuoteResponse quote, Optional<String> customerName, Letterhead business) {
        NumberFormat money = NumberFormat.getCurrencyInstance(LOCALE);
        money.setCurrency(Currency.getInstance(business.currency()));
        NumberFormat quantity = NumberFormat.getNumberInstance(LOCALE);
        quantity.setMaximumFractionDigits(3);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document(PageSize.A4, 48, 48, 48, 48);
        try {
            PdfWriter writer = PdfWriter.getInstance(document, out);
            document.addTitle("Quote " + quote.number());
            document.addCreator(business.name());
            document.open();
            document.add(header(quote, business));
            document.add(recipient(quote, customerName));
            document.add(lines(quote, money, quantity));
            document.add(totals(quote, money));
            quote.note().ifPresent(note -> addText(document, note, text(10), 12));
            business.quoteTerms().ifPresent(terms -> addText(document, terms, text(8, MUTED), 18));
            document.close();
            writer.close();
        } catch (DocumentException e) {
            throw new IllegalStateException("The quote PDF could not be written", e);
        }
        return out.toByteArray();
    }

    private PdfPTable header(QuoteResponse quote, Letterhead business) {
        PdfPTable table = table(2, new float[] {60, 40});
        PdfPCell from = cell();
        from.addElement(new Paragraph(business.name(), bold(16)));
        List<String> details = new ArrayList<>();
        business.legalName().filter(name -> !name.equals(business.name())).ifPresent(details::add);
        business.address().ifPresent(details::add);
        business.phone().ifPresent(details::add);
        business.email().ifPresent(details::add);
        business.website().ifPresent(details::add);
        details.forEach(line -> from.addElement(new Paragraph(line, text(9, MUTED))));
        table.addCell(from);

        PdfPCell what = cell();
        what.setHorizontalAlignment(Element.ALIGN_RIGHT);
        what.addElement(right(new Paragraph("Quote " + quote.number(), bold(16))));
        what.addElement(right(new Paragraph("Issued " + DAY.format(quote.issueDate()), text(9))));
        what.addElement(right(new Paragraph("Valid until " + DAY.format(quote.validUntil()), text(9))));
        business.gstNumber()
                .ifPresent(number -> what.addElement(right(new Paragraph("GST " + number, text(9, MUTED)))));
        business.nzbn().ifPresent(number -> what.addElement(right(new Paragraph("NZBN " + number, text(9, MUTED)))));
        table.addCell(what);
        table.setSpacingAfter(24);
        return table;
    }

    private PdfPTable recipient(QuoteResponse quote, Optional<String> customerName) {
        PdfPTable table = table(1, new float[] {100});
        PdfPCell cell = cell();
        customerName.ifPresent(name -> cell.addElement(new Paragraph("For " + name, bold(11))));
        cell.addElement(new Paragraph(quote.title(), text(11)));
        table.addCell(cell);
        table.setSpacingAfter(16);
        return table;
    }

    private PdfPTable lines(QuoteResponse quote, NumberFormat money, NumberFormat quantity) {
        PdfPTable table = table(4, new float[] {52, 12, 18, 18});
        table.setHeaderRows(1);
        table.addCell(heading("Description", Element.ALIGN_LEFT));
        table.addCell(heading("Quantity", Element.ALIGN_RIGHT));
        table.addCell(heading("Price", Element.ALIGN_RIGHT));
        table.addCell(heading("Amount", Element.ALIGN_RIGHT));
        for (QuoteLineResponse line : quote.lines()) {
            table.addCell(row(line.description(), Element.ALIGN_LEFT));
            table.addCell(row(quantity.format(line.quantity()), Element.ALIGN_RIGHT));
            table.addCell(row(money.format(line.unitPrice()), Element.ALIGN_RIGHT));
            table.addCell(row(money.format(line.lineTotal()), Element.ALIGN_RIGHT));
        }
        return table;
    }

    private PdfPTable totals(QuoteResponse quote, NumberFormat money) {
        PdfPTable table = table(2, new float[] {82, 18});
        table.setSpacingBefore(8);
        if (quote.gstRate().signum() == 0) {
            addTotal(table, "Total (no GST charged)", money.format(quote.subtotalExclGst()), true);
        } else {
            BigDecimal percent = quote.gstRate()
                    .movePointRight(2)
                    .setScale(1, RoundingMode.HALF_UP)
                    .stripTrailingZeros();
            addTotal(table, "Total (excl. GST)", money.format(quote.subtotalExclGst()), false);
            addTotal(table, "GST (" + percent.toPlainString() + "%)", money.format(quote.gstAmount()), false);
            addTotal(table, "Total (incl. GST)", money.format(quote.totalInclGst()), true);
        }
        table.setSpacingAfter(8);
        return table;
    }

    private void addTotal(PdfPTable table, String label, String amount, boolean strong) {
        Font font = strong ? bold(10) : text(10);
        PdfPCell name = cell(new Phrase(label, font));
        name.setHorizontalAlignment(Element.ALIGN_RIGHT);
        PdfPCell value = cell(new Phrase(amount, font));
        value.setHorizontalAlignment(Element.ALIGN_RIGHT);
        table.addCell(name);
        table.addCell(value);
    }

    private static void addText(Document document, String text, Font font, float spacingBefore) {
        Paragraph paragraph = new Paragraph(text, font);
        paragraph.setSpacingBefore(spacingBefore);
        document.add(paragraph);
    }

    private PdfPCell heading(String text, int alignment) {
        PdfPCell cell = cell(new Phrase(text, bold(9)));
        cell.setHorizontalAlignment(alignment);
        cell.setBorder(Rectangle.BOTTOM);
        cell.setBorderColor(RULE);
        cell.setPaddingBottom(6);
        return cell;
    }

    private PdfPCell row(String text, int alignment) {
        PdfPCell cell = cell(new Phrase(text, text(10)));
        cell.setHorizontalAlignment(alignment);
        cell.setBorder(Rectangle.BOTTOM);
        cell.setBorderColor(RULE);
        cell.setPaddingTop(5);
        cell.setPaddingBottom(6);
        return cell;
    }

    private static PdfPTable table(int columns, float[] widths) {
        PdfPTable table = new PdfPTable(columns);
        table.setWidthPercentage(100);
        table.setWidths(widths);
        return table;
    }

    private static PdfPCell cell() {
        PdfPCell cell = new PdfPCell();
        cell.setBorder(Rectangle.NO_BORDER);
        cell.setPadding(0);
        return cell;
    }

    private static PdfPCell cell(Phrase phrase) {
        PdfPCell cell = new PdfPCell(phrase);
        cell.setBorder(Rectangle.NO_BORDER);
        cell.setPadding(2);
        return cell;
    }

    private static Paragraph right(Paragraph paragraph) {
        paragraph.setAlignment(Element.ALIGN_RIGHT);
        return paragraph;
    }

    private Font text(float size) {
        return new Font(regular, size);
    }

    private Font text(float size, Color color) {
        return new Font(regular, size, Font.NORMAL, color);
    }

    private Font bold(float size) {
        return new Font(bold, size);
    }

    /** A font of the classpath, embedded as a subset with Unicode (Identity-H) encoding. */
    private static BaseFont font(String path) {
        try (InputStream in = QuotePdfWriter.class.getClassLoader().getResourceAsStream(path)) {
            if (in == null) {
                throw new IllegalStateException("Missing font " + path);
            }
            return BaseFont.createFont(path, BaseFont.IDENTITY_H, BaseFont.EMBEDDED, true, in.readAllBytes(), null);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (DocumentException e) {
            throw new IllegalStateException("Font " + path + " could not be read", e);
        }
    }
}
