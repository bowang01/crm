package nz.co.fernwork.crm.shared.mail;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Entities;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;
import org.jsoup.safety.Cleaner;
import org.jsoup.safety.Safelist;
import org.jsoup.select.NodeVisitor;

/**
 * HTML of email, read and cleaned with jsoup (docs/adr/0018, docs/adr/0019). The CRM never trusts HTML: what a
 * member writes is cleaned with a narrow allow list before it is stored or sent; received mail is cleaned with a
 * wider one that keeps its layout, and is shown only in a frame where nothing can run.
 */
public final class EmailHtml {

    /** The cleaned HTML of an email is at most this long. */
    public static final int MAX_HTML = 100_000;

    /** Where a member's signature picture is served; the only picture the cleaning keeps. */
    public static final String SIGNATURE_IMAGE_PATH = "/api/v1/me/signature/images/";

    private static final Pattern SIGNATURE_IMAGE =
            Pattern.compile("^" + Pattern.quote(SIGNATURE_IMAGE_PATH) + "([0-9a-fA-F-]{36})$");

    private static final Set<String> BLOCKS = Set.of(
            "p", "div", "h1", "h2", "h3", "h4", "h5", "h6", "tr", "table", "blockquote", "ul", "ol", "pre", "hr");

    private static final Set<String> STYLE_PROPERTIES = Set.of("color", "font-size", "text-align");

    /** Plain values only: a colour, a size or an alignment, nothing that loads or runs anything. */
    private static final Pattern STYLE_VALUE = Pattern.compile("[#a-zA-Z0-9.%(), -]{1,40}");

    private static final Safelist SAFELIST = new Safelist()
            .addTags("p", "br", "strong", "b", "em", "i", "u", "s", "ul", "ol", "li", "a", "span", "div", "img")
            .addAttributes(":all", "style")
            .addAttributes("a", "href", "target")
            .addProtocols("a", "href", "http", "https", "mailto")
            .addEnforcedAttribute("a", "rel", "noopener")
            .addAttributes("img", "src", "alt", "width", "height");

    /** The cleaned HTML of a received mail is at most this long; a longer one is shown as text. */
    public static final int MAX_RECEIVED_HTML = 500_000;

    /** Layout properties a received mail keeps; nothing that loads or places anything outside its box. */
    private static final Set<String> RECEIVED_STYLE_PROPERTIES = Set.of(
            "color",
            "background-color",
            "font-size",
            "font-weight",
            "font-style",
            "font-family",
            "text-align",
            "text-decoration",
            "vertical-align",
            "line-height",
            "letter-spacing",
            "white-space",
            "width",
            "max-width",
            "min-width",
            "height",
            "max-height",
            "margin",
            "margin-top",
            "margin-right",
            "margin-bottom",
            "margin-left",
            "padding",
            "padding-top",
            "padding-right",
            "padding-bottom",
            "padding-left",
            "border",
            "border-top",
            "border-right",
            "border-bottom",
            "border-left",
            "border-color",
            "border-width",
            "border-style",
            "border-collapse",
            "border-spacing",
            "border-radius",
            "display");

    private static final Pattern RECEIVED_STYLE_VALUE = Pattern.compile("[#a-zA-Z0-9.%(),'\" !-]{1,120}");

    /**
     * Marks where the earlier mail a reply quotes begins, so the page can fold it away. Set before cleaning,
     * because the classes and ids mail programs use for it are not kept.
     */
    public static final String QUOTE_MARK = "data-crm-quote";

    /** Where mail programs put the quoted mail: Gmail, Outlook (web and desktop), Apple Mail, Thunderbird, Yahoo. */
    private static final String QUOTE_START = "div.gmail_quote, blockquote.gmail_quote, #appendonsend,"
            + " #divRplyFwdMsg, #mail-editor-reference-message-container, blockquote[type=cite], .moz-cite-prefix,"
            + " .yahoo_quoted, div[style*='border-top:solid #E1E1E1'], div[style*='border-top:solid #B5C4DF']";

    private static final Safelist RECEIVED = Safelist.relaxed()
            .addTags("font", "center", "hr", "span", "div", "small", "big", "s", "strike", "del", "ins", "abbr")
            .addAttributes(":all", "style", "align", "valign", "width", "height", "bgcolor", "dir", QUOTE_MARK)
            .addAttributes("table", "border", "cellpadding", "cellspacing")
            .addAttributes("font", "color", "size", "face")
            .addAttributes("a", "href", "title")
            .removeProtocols("a", "href", "ftp")
            .addAttributes("img", "src", "alt", "title")
            .removeProtocols("img", "src", "http", "https")
            .addProtocols("img", "src", "http", "https", "cid");

    private EmailHtml() {}

    /**
     * The HTML of a received mail, made safe to show in a frame without scripts: layout, tables, fonts and colours
     * are kept; scripts, style blocks, forms, frames and every event attribute are dropped; links only to http,
     * https or mailto open in a new tab; pictures only from http, https or the mail's own parts (cid:). Empty when
     * nothing is left or the result is longer than {@link #MAX_RECEIVED_HTML}.
     */
    public static Optional<String> cleanReceived(String html) {
        // Far larger than anything kept after cleaning: not parsed at all (the text is shown instead)
        if (html == null || html.isBlank() || html.length() > MAX_RECEIVED_HTML * 4) {
            return Optional.empty();
        }
        Document received = Jsoup.parse(html);
        // A sender's own mark means nothing: only the first place a mail program quotes is marked
        received.select("[" + QUOTE_MARK + "]").removeAttr(QUOTE_MARK);
        Element quote = received.selectFirst(QUOTE_START);
        if (quote != null) {
            quote.attr(QUOTE_MARK, "");
        }
        Document clean = new Cleaner(RECEIVED).clean(received);
        for (Element styled : clean.select("[style]")) {
            String style = filterStyle(styled.attr("style"), RECEIVED_STYLE_PROPERTIES, RECEIVED_STYLE_VALUE);
            if (style.isEmpty()) {
                styled.removeAttr("style");
            } else {
                styled.attr("style", style);
            }
        }
        for (Element link : clean.select("a[href]")) {
            link.attr("target", "_blank").attr("rel", "noopener noreferrer");
        }
        clean.outputSettings(output());
        String result = clean.body().html().strip();
        if (result.length() > MAX_RECEIVED_HTML || isBlank(result)) {
            return Optional.empty();
        }
        return Optional.of(result);
    }

    /**
     * The received HTML as the CRM shows it: a picture of the mail's own parts (cid:) points to where that part
     * is served; one whose part was not kept is removed.
     */
    public static String withPartUrls(String html, Map<String, String> urlsByContentId) {
        Document document = Jsoup.parseBodyFragment(html == null ? "" : html);
        for (Element image : document.select("img[src^=cid:]")) {
            // RFC 2392: the cid URL is URL-encoded (%40 for @), the Content-ID header is not
            String contentId = decoded(image.attr("src").substring(4).strip());
            Optional<String> url = Optional.ofNullable(urlsByContentId.get(contentId));
            if (url.isPresent()) {
                image.attr("src", url.get());
            } else {
                image.remove();
            }
        }
        document.outputSettings(output());
        return document.body().html();
    }

    private static String decoded(String cid) {
        try {
            return java.net.URLDecoder.decode(cid.replace("+", "%2B"), java.nio.charset.StandardCharsets.UTF_8);
        } catch (IllegalArgumentException malformed) {
            return cid;
        }
    }

    /**
     * What a member wrote, made safe: only the allowed tags and attributes, links only to http, https or mailto,
     * style only with colour, font size and alignment, and pictures only when they are signature pictures of the
     * CRM (the sender's own are made inline parts when the email is written; others are removed then).
     */
    public static String clean(String html) {
        Document dirty = Jsoup.parseBodyFragment(html == null ? "" : html);
        Document clean = new Cleaner(SAFELIST).clean(dirty);
        for (Element image : clean.select("img")) {
            if (!SIGNATURE_IMAGE.matcher(image.attr("src")).matches()) {
                image.remove();
            }
        }
        for (Element styled : clean.select("[style]")) {
            String style = filterStyle(styled.attr("style"));
            if (style.isEmpty()) {
                styled.removeAttr("style");
            } else {
                styled.attr("style", style);
            }
        }
        for (Element link : clean.select("a[target]")) {
            if (!link.attr("target").equals("_blank")) {
                link.removeAttr("target");
            }
        }
        clean.outputSettings(output());
        return clean.body().html();
    }

    /** Whether the HTML shows nothing: no text and no picture. */
    public static boolean isBlank(String html) {
        Document document = Jsoup.parseBodyFragment(html == null ? "" : html);
        return document.body().text().isBlank() && document.select("img").isEmpty();
    }

    /** Plain text as HTML: one paragraph per paragraph, lines kept, everything escaped. */
    public static String fromText(String text) {
        StringBuilder html = new StringBuilder();
        for (String paragraph : (text == null ? "" : text.strip()).split("\\R\\s*\\R")) {
            if (paragraph.isBlank()) {
                continue;
            }
            html.append("<p>");
            html.append(String.join(
                    "<br>", paragraph.strip().lines().map(Entities::escape).toList()));
            html.append("</p>");
        }
        return html.toString();
    }

    /** The ids of the signature pictures the HTML shows, in order, each once. */
    public static List<UUID> signatureImageIds(String html) {
        Set<UUID> ids = new LinkedHashSet<>();
        for (Element image : Jsoup.parseBodyFragment(html == null ? "" : html).select("img")) {
            signatureImageId(image.attr("src")).ifPresent(ids::add);
        }
        return List.copyOf(ids);
    }

    /**
     * The HTML as it is sent: signature pictures with a Content-ID point to it (cid:), every other picture is
     * removed.
     */
    public static String withInlineImages(String html, Map<UUID, String> contentIds) {
        Document document = Jsoup.parseBodyFragment(html == null ? "" : html);
        for (Element image : document.select("img")) {
            Optional<String> contentId = signatureImageId(image.attr("src")).map(contentIds::get);
            if (contentId.isPresent()) {
                image.attr("src", "cid:" + contentId.get());
            } else {
                image.remove();
            }
        }
        document.outputSettings(output());
        return document.body().html();
    }

    /** The HTML with only these signature pictures; any other picture is removed (a member shows only their own). */
    public static String keepSignatureImages(String html, Set<UUID> allowed) {
        Document document = Jsoup.parseBodyFragment(html == null ? "" : html);
        for (Element image : document.select("img")) {
            if (signatureImageId(image.attr("src")).filter(allowed::contains).isEmpty()) {
                image.remove();
            }
        }
        document.outputSettings(output());
        return document.body().html();
    }

    /** The readable text: line breaks for br and blocks, list items as "- ", links as "text (address)". */
    public static String toText(String html) {
        Document document = Jsoup.parse(html == null ? "" : html);
        document.select("script, style, head, title, template").remove();
        TextCollector collector = new TextCollector();
        document.body().traverse(collector);
        return collector.text();
    }

    private static Optional<UUID> signatureImageId(String src) {
        Matcher matcher = SIGNATURE_IMAGE.matcher(src);
        if (!matcher.matches()) {
            return Optional.empty();
        }
        try {
            return Optional.of(UUID.fromString(matcher.group(1)));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    /** Keeps the allowed declarations with plain values; drops everything else. */
    static String filterStyle(String style) {
        return filterStyle(style, STYLE_PROPERTIES, STYLE_VALUE);
    }

    private static String filterStyle(String style, Set<String> properties, Pattern values) {
        StringBuilder kept = new StringBuilder();
        for (String declaration : style.split(";")) {
            int colon = declaration.indexOf(':');
            if (colon <= 0) {
                continue;
            }
            String property = declaration.substring(0, colon).strip().toLowerCase(Locale.ROOT);
            String value = declaration.substring(colon + 1).strip();
            String lower = value.toLowerCase(Locale.ROOT);
            if (!properties.contains(property)
                    || !values.matcher(value).matches()
                    || lower.contains("url")
                    || lower.contains("expression")
                    || lower.contains("var(")) {
                continue;
            }
            if (!kept.isEmpty()) {
                kept.append("; ");
            }
            kept.append(property).append(": ").append(value);
        }
        return kept.toString();
    }

    private static Document.OutputSettings output() {
        return new Document.OutputSettings().prettyPrint(false);
    }

    private static final class TextCollector implements NodeVisitor {

        private final StringBuilder out = new StringBuilder();

        @Override
        public void head(Node node, int depth) {
            if (node instanceof TextNode text) {
                String value = text.text();
                if (!value.isBlank() || (!out.isEmpty() && out.charAt(out.length() - 1) != '\n')) {
                    out.append(value);
                }
            } else if (node instanceof Element element) {
                String name = element.normalName();
                if (name.equals("li")) {
                    newLine();
                    out.append("- ");
                } else if (BLOCKS.contains(name)) {
                    newLine();
                }
            }
        }

        @Override
        public void tail(Node node, int depth) {
            if (node instanceof Element element) {
                String name = element.normalName();
                if (name.equals("br")) {
                    out.append('\n');
                } else if (name.equals("a")) {
                    link(element);
                } else if (name.equals("p") || name.matches("h[1-6]")) {
                    newLine();
                    out.append('\n');
                } else if (name.equals("td")) {
                    out.append(' ');
                } else if (BLOCKS.contains(name) || name.equals("li")) {
                    newLine();
                }
            }
        }

        /** "text (address)", unless the text is the address already. */
        private void link(Element element) {
            String href = element.attr("href").strip();
            String lower = href.toLowerCase(Locale.ROOT);
            if (!(lower.startsWith("http://") || lower.startsWith("https://") || lower.startsWith("mailto:"))) {
                return;
            }
            String shown = lower.startsWith("mailto:") ? href.substring(7) : href;
            String text = element.text().strip();
            if (!text.equalsIgnoreCase(shown) && !text.equalsIgnoreCase(href)) {
                out.append(" (").append(shown).append(')');
            }
        }

        private void newLine() {
            if (!out.isEmpty() && out.charAt(out.length() - 1) != '\n') {
                out.append('\n');
            }
        }

        String text() {
            return out.toString()
                    .replace('\u00a0', ' ')
                    .replaceAll("[ \\t]+", " ")
                    .replaceAll(" *\\n *", "\n")
                    .replaceAll("\\n{3,}", "\n\n")
                    .strip();
        }
    }
}
