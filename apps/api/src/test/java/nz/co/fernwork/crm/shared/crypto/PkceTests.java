package nz.co.fernwork.crm.shared.crypto;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PkceTests {

    @Test
    void theChallengeIsTheExampleOfRfc7636() {
        assertThat(Pkce.challenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"))
                .isEqualTo("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM");
    }

    @Test
    void randomTokensAreUrlSafeAndDifferent() {
        String first = Pkce.randomToken();

        assertThat(first).matches("[A-Za-z0-9_-]{43}").isNotEqualTo(Pkce.randomToken());
    }
}
