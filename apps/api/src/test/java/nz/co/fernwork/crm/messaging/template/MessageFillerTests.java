package nz.co.fernwork.crm.messaging.template;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.Optional;
import nz.co.fernwork.crm.messaging.template.MessageFiller.Values;
import org.junit.jupiter.api.Test;

class MessageFillerTests {

    @Test
    void everyWordIsFilledAndTheNameIsTheFirstNameOnly() {
        Values values = new Values(
                "Aroha Te Rangi Smith",
                Optional.of("Deck build"),
                Optional.of(new BigDecimal("1234.5")),
                "Ben Jones",
                "Kauri Ltd");

        String text = MessageFiller.fill(
                "Kia ora {name}, your {project} costs {amount} excluding GST. {me}, {business}", values);

        assertThat(text)
                .isEqualTo("Kia ora Aroha, your Deck build costs $1,234.50 excluding GST. Ben Jones, Kauri Ltd");
    }

    @Test
    void aWordUsedTwiceIsFilledTwice() {
        Values values = new Values("Mere", Optional.empty(), Optional.empty(), "Ben", "Kauri Ltd");

        assertThat(MessageFiller.fill("{name} and {name}", values)).isEqualTo("Mere and Mere");
    }

    @Test
    void aWordWithoutAValueBecomesEmpty() {
        Values values = new Values("Mere", Optional.empty(), Optional.empty(), "Ben", "Kauri Ltd");

        assertThat(MessageFiller.fill("Re: {project}|{amount}|", values)).isEqualTo("Re: ||");
    }

    @Test
    void unknownWordsAndOtherBracesStayAsTyped() {
        Values values = new Values("Mere", Optional.empty(), Optional.empty(), "Ben", "Kauri Ltd");

        assertThat(MessageFiller.fill("{unknown} {NAME} { name } {{name}", values))
                .isEqualTo("{unknown} {NAME} { name } {Mere");
    }

    @Test
    void aNameWithExtraSpacesOrNoNameStillWorks() {
        assertThat(MessageFiller.fill("Hi {name}!", values("  Hemi   Ngata "))).isEqualTo("Hi Hemi!");
        assertThat(MessageFiller.fill("Hi {name}!", values(""))).isEqualTo("Hi !");
        assertThat(MessageFiller.fill("Hi {name}!", values("   "))).isEqualTo("Hi !");
    }

    @Test
    void amountsUseNewZealandMoneyFormat() {
        assertThat(fillAmount("0")).isEqualTo("$0.00");
        assertThat(fillAmount("0.016")).isEqualTo("$0.02");
        assertThat(fillAmount("1000000")).isEqualTo("$1,000,000.00");
        assertThat(fillAmount("-5")).contains("5.00");
    }

    @Test
    void textWithoutWordsIsReturnedAsIs() {
        assertThat(MessageFiller.fill("", values("A"))).isEmpty();
        assertThat(MessageFiller.fill("No words here", values("A"))).isEqualTo("No words here");
    }

    private static String fillAmount(String amount) {
        return MessageFiller.fill(
                "{amount}", new Values("A", Optional.empty(), Optional.of(new BigDecimal(amount)), "B", "C"));
    }

    private static Values values(String personName) {
        return new Values(personName, Optional.empty(), Optional.empty(), "Ben", "Kauri Ltd");
    }

    @Test
    void valuesFilledIntoHtmlAreEscaped() {
        MessageFiller.Values values = new MessageFiller.Values(
                "Kim <b>Lee</b>", java.util.Optional.of("Deck & stairs"), java.util.Optional.empty(), "Bo", "Acme");

        assertThat(MessageFiller.fillHtml("<p>Hi {name}, about {project}</p>", values))
                .isEqualTo("<p>Hi Kim, about Deck &amp; stairs</p>");
        assertThat(MessageFiller.fillHtml("<p>{business} {me}</p>", values)).isEqualTo("<p>Acme Bo</p>");
    }
}
