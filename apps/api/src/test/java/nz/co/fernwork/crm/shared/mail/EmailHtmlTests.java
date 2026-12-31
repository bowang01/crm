package nz.co.fernwork.crm.shared.mail;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class EmailHtmlTests {

    @Test
    void paragraphsAndBreaksBecomeLines() {
        assertThat(EmailHtml.toText("<p>Kia ora Kim,</p><p>Line one<br>line two</p>"))
                .isEqualTo("Kia ora Kim,\n\nLine one\nline two");
    }

    @Test
    void scriptsStylesAndTheHeadAreLeftOut() {
        assertThat(EmailHtml.toText("<html><head><title>T</title><style>p{color:red}</style></head>"
                        + "<body><script>alert(1)</script><div>Hello</div></body></html>"))
                .isEqualTo("Hello");
    }

    @Test
    void listItemsGetADashAndEntitiesAreDecoded() {
        assertThat(EmailHtml.toText("<ul><li>Fish &amp; chips</li><li>5&nbsp;&lt;&nbsp;6</li></ul>"))
                .isEqualTo("- Fish & chips\n- 5 < 6");
    }

    @Test
    void nothingGivesNothing() {
        assertThat(EmailHtml.toText(null)).isEmpty();
        assertThat(EmailHtml.toText("")).isEmpty();
    }

    private static final String IMAGE = "/api/v1/me/signature/images/0190f3a2-0000-7000-8000-000000000001";

    @Test
    void cleaningKeepsTheEditorsFormatting() {
        String html = "<p style=\"text-align: center\"><strong>Bold</strong> <em>it</em> <u>u</u> <s>s</s>"
                + " <span style=\"color: #ff0000; font-size: 18px\">red</span></p><ul><li>one</li></ul>";

        assertThat(EmailHtml.clean(html)).isEqualTo(html.replace("text-align: center", "text-align: center"));
    }

    @Test
    void cleaningRemovesScriptsHandlersAndDangerousLinks() {
        assertThat(EmailHtml.clean("<p onclick=\"x()\">Hi<script>alert(1)</script></p>"))
                .isEqualTo("<p>Hi</p>");
        assertThat(EmailHtml.clean("<a href=\"javascript:alert(1)\">x</a>")).isEqualTo("<a rel=\"noopener\">x</a>");
        assertThat(EmailHtml.clean("<a href=\"https://acme.co.nz\" target=\"_blank\">x</a>"))
                .isEqualTo("<a href=\"https://acme.co.nz\" target=\"_blank\" rel=\"noopener\">x</a>");
        assertThat(EmailHtml.clean("<h1>Title</h1><table><tr><td>cell</td></tr></table><iframe src=x></iframe>"))
                .isEqualTo("Titlecell");
    }

    @Test
    void stylesKeepOnlyPlainColourSizeAndAlignment() {
        assertThat(EmailHtml.clean("<span style=\"background: url(https://x/y.png); color: red\">a</span>"))
                .isEqualTo("<span style=\"color: red\">a</span>");
        assertThat(EmailHtml.clean("<span style=\"color: expression(alert(1))\">a</span>"))
                .isEqualTo("<span>a</span>");
        assertThat(EmailHtml.clean("<p style=\"position: fixed; top: 0\">a</p>"))
                .isEqualTo("<p>a</p>");
    }

    @Test
    void onlySignaturePicturesOfTheCrmStay() {
        assertThat(EmailHtml.clean(
                        "<img src=\"https://tracker.example/p.gif\"><img src=\"" + IMAGE + "\" alt=\"Logo\">"))
                .isEqualTo("<img src=\"" + IMAGE + "\" alt=\"Logo\">");
        assertThat(EmailHtml.clean("<img src=\"data:image/png;base64,AAAA\">")).isEmpty();
    }

    @Test
    void signaturePicturesBecomeInlinePartsAndOthersGo() {
        UUID own = UUID.fromString("0190f3a2-0000-7000-8000-000000000001");
        String html = "<p>Bo</p><img src=\"" + IMAGE + "\"><img src=\"" + SIGNATURE_OTHER + "\">";

        assertThat(EmailHtml.signatureImageIds(html)).hasSize(2).startsWith(own);
        assertThat(EmailHtml.withInlineImages(html, Map.of(own, "logo1@crm")))
                .isEqualTo("<p>Bo</p><img src=\"cid:logo1@crm\">");
    }

    private static final String SIGNATURE_OTHER = "/api/v1/me/signature/images/0190f3a2-0000-7000-8000-000000000002";

    @Test
    void plainTextBecomesEscapedParagraphs() {
        assertThat(EmailHtml.fromText("Kia ora <Kim>,\n\nLine one\nline & two\n"))
                .isEqualTo("<p>Kia ora &lt;Kim&gt;,</p><p>Line one<br>line &amp; two</p>");
    }

    @Test
    void theTextShowsWhereLinksGo() {
        assertThat(EmailHtml.toText("<p>See <a href=\"https://acme.co.nz/q\">your quote</a> or"
                        + " <a href=\"mailto:bo@acme.co.nz\">bo@acme.co.nz</a></p>"))
                .isEqualTo("See your quote (https://acme.co.nz/q) or bo@acme.co.nz");
    }

    @Test
    void anEmptyEditorIsBlank() {
        assertThat(EmailHtml.isBlank("<p></p><p> </p>")).isTrue();
        assertThat(EmailHtml.isBlank("<p>x</p>")).isFalse();
        assertThat(EmailHtml.isBlank("<img src=\"" + IMAGE + "\">")).isFalse();
    }

    @Test
    void receivedMailLosesWhatCouldRunOrTrack() {
        String cleaned = EmailHtml.cleanReceived("<html><head><style>p{}</style><script>alert(1)</script></head>"
                        + "<body><p onclick=\"x()\" style=\"color: red; background: url(https://t.example/p)\">Hi</p>"
                        + "<a href=\"javascript:alert(1)\">bad</a><form action=\"https://x.example\"><input></form>"
                        + "<iframe src=\"https://x.example\"></iframe></body></html>")
                .orElseThrow();

        assertThat(cleaned)
                .doesNotContain("script", "onclick", "url(", "javascript:", "form", "input", "iframe", "<style")
                .contains("color: red")
                .contains("Hi");
    }

    @Test
    void receivedMailKeepsItsLayoutAndPictures() {
        String cleaned = EmailHtml.cleanReceived("<table width=\"600\" cellpadding=\"4\"><tr>"
                        + "<td bgcolor=\"#eeeeee\" style=\"padding: 8px\"><img src=\"cid:logo@kim\" alt=\"Logo\">"
                        + "<img src=\"https://cdn.example/a.png\"><a href=\"https://kim.example\">Site</a></td>"
                        + "</tr></table>")
                .orElseThrow();

        assertThat(cleaned)
                .contains("<table", "width=\"600\"", "cellpadding=\"4\"", "bgcolor=\"#eeeeee\"", "padding: 8px")
                .contains("src=\"cid:logo@kim\"", "src=\"https://cdn.example/a.png\"")
                .contains("target=\"_blank\"", "rel=\"noopener noreferrer\"");
    }

    @Test
    void receivedMailTooLargeOrEmptyKeepsNoHtml() {
        assertThat(EmailHtml.cleanReceived("<p>" + "x".repeat(500_001) + "</p>"))
                .isEmpty();
        assertThat(EmailHtml.cleanReceived("<script>alert(1)</script>")).isEmpty();
    }

    @Test
    void contentIdPicturesPointAtTheirStoredPart() {
        String html = EmailHtml.withPartUrls(
                "<p><img src=\"cid:logo@kim\"><img src=\"cid:gone@kim\"></p>",
                Map.of("logo@kim", "/api/v1/inbox/attachments/1/content?inline=true"));

        assertThat(html)
                .contains("src=\"/api/v1/inbox/attachments/1/content?inline=true\"")
                .doesNotContain("gone");
    }

    @Test
    void theQuotedMailOfAReplyIsMarkedOnce() {
        String cleaned = EmailHtml.cleanReceived("<div data-crm-quote>Sure</div><div>Thanks!</div>"
                        + "<div class=\"gmail_quote\"><div>On Mon, Kim wrote:</div>"
                        + "<blockquote class=\"gmail_quote\">Earlier</blockquote></div>")
                .orElseThrow();

        assertThat(cleaned).containsOnlyOnce("data-crm-quote");
        assertThat(cleaned.indexOf("data-crm-quote")).isGreaterThan(cleaned.indexOf("Thanks!"));
        assertThat(cleaned).doesNotContain("class=");
    }
}
