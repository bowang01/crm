package nz.co.fernwork.crm.messaging.template;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.util.Locale;
import java.util.Optional;
import org.jsoup.nodes.Entities;

/**
 * Fills the words in braces of a template for a record: {name} the person's first name, {project} the lead
 * or project name, {amount} its amount excluding GST, {me} the sender and {business} the business. A word
 * with no value becomes empty; other braces stay as typed.
 */
public final class MessageFiller {

    private MessageFiller() {}

    /** What the words stand for. */
    public record Values(
            String personName,
            Optional<String> recordName,
            Optional<BigDecimal> amount,
            String senderName,
            String businessName) {}

    /** The same for HTML: the values are escaped, so a name cannot add markup (docs/adr/0018). */
    public static String fillHtml(String html, Values values) {
        Values escaped = new Values(
                Entities.escape(values.personName()),
                values.recordName().map(Entities::escape),
                values.amount(),
                Entities.escape(values.senderName()),
                Entities.escape(values.businessName()));
        return fill(html, escaped);
    }

    public static String fill(String text, Values values) {
        String firstName = values.personName().strip().split("\\s+", 2)[0];
        String amount = values.amount()
                .map(value ->
                        NumberFormat.getCurrencyInstance(Locale.of("en", "NZ")).format(value))
                .orElse("");
        return text.replace("{name}", firstName)
                .replace("{project}", values.recordName().orElse(""))
                .replace("{amount}", amount)
                .replace("{me}", values.senderName())
                .replace("{business}", values.businessName());
    }
}
