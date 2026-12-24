package nz.co.fernwork.crm.shared.pdf;

import java.awt.Color;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import org.openpdf.text.Document;
import org.openpdf.text.DocumentException;
import org.openpdf.text.Element;
import org.openpdf.text.Font;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Phrase;
import org.openpdf.text.Rectangle;
import org.openpdf.text.pdf.BaseFont;
import org.openpdf.text.pdf.PdfPCell;
import org.openpdf.text.pdf.PdfPTable;

/**
 * The look shared by the documents a business sends (ADR 0004): fonts, tables and cells. Noto Sans is embedded, so
 * macrons print. Amounts and dates use the en-NZ formats.
 */
public abstract class PdfDocumentWriter {

    protected static final Locale LOCALE = Locale.forLanguageTag("en-NZ");
    protected static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    protected static final Color MUTED = new Color(0x6b, 0x72, 0x80);
    private static final Color RULE = new Color(0xd1, 0xd5, 0xdb);

    private final BaseFont regular;
    private final BaseFont bold;

    protected PdfDocumentWriter() {
        regular = font("fonts/NotoSans-Regular.ttf");
        bold = font("fonts/NotoSans-Bold.ttf");
    }

    protected void addTotal(PdfPTable table, String label, String amount, boolean strong) {
        Font font = strong ? bold(10) : text(10);
        PdfPCell name = cell(new Phrase(label, font));
        name.setHorizontalAlignment(Element.ALIGN_RIGHT);
        PdfPCell value = cell(new Phrase(amount, font));
        value.setHorizontalAlignment(Element.ALIGN_RIGHT);
        table.addCell(name);
        table.addCell(value);
    }

    protected static void addText(Document document, String text, Font font, float spacingBefore) {
        Paragraph paragraph = new Paragraph(text, font);
        paragraph.setSpacingBefore(spacingBefore);
        document.add(paragraph);
    }

    protected PdfPCell heading(String text, int alignment) {
        PdfPCell cell = cell(new Phrase(text, bold(9)));
        cell.setHorizontalAlignment(alignment);
        cell.setBorder(Rectangle.BOTTOM);
        cell.setBorderColor(RULE);
        cell.setPaddingBottom(6);
        return cell;
    }

    protected PdfPCell row(String text, int alignment) {
        PdfPCell cell = cell(new Phrase(text, text(10)));
        cell.setHorizontalAlignment(alignment);
        cell.setBorder(Rectangle.BOTTOM);
        cell.setBorderColor(RULE);
        cell.setPaddingTop(5);
        cell.setPaddingBottom(6);
        return cell;
    }

    protected static PdfPTable table(int columns, float[] widths) {
        PdfPTable table = new PdfPTable(columns);
        table.setWidthPercentage(100);
        table.setWidths(widths);
        return table;
    }

    protected static PdfPCell cell() {
        PdfPCell cell = new PdfPCell();
        cell.setBorder(Rectangle.NO_BORDER);
        cell.setPadding(0);
        return cell;
    }

    protected static PdfPCell cell(Phrase phrase) {
        PdfPCell cell = new PdfPCell(phrase);
        cell.setBorder(Rectangle.NO_BORDER);
        cell.setPadding(2);
        return cell;
    }

    protected static Paragraph right(Paragraph paragraph) {
        paragraph.setAlignment(Element.ALIGN_RIGHT);
        return paragraph;
    }

    protected Font text(float size) {
        return new Font(regular, size);
    }

    protected Font text(float size, Color color) {
        return new Font(regular, size, Font.NORMAL, color);
    }

    protected Font bold(float size) {
        return new Font(bold, size);
    }

    /** A font of the classpath, embedded as a subset with Unicode (Identity-H) encoding. */
    private static BaseFont font(String path) {
        try (InputStream in = PdfDocumentWriter.class.getClassLoader().getResourceAsStream(path)) {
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
