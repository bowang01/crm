package nz.co.fernwork.crm.tenancy.user;

import nz.co.fernwork.crm.shared.mail.ButtonEmail;

/**
 * The text of a password reset email (docs/adr/0023): HTML with a button and the plain text part. The token goes after
 * "#", so it never reaches a server or proxy log (the web app's reset page reads it from there).
 */
record PasswordResetEmail(String subject, String body, String html) {

    /** The path of the web app's reset page. */
    static final String RESET_PATH = "/reset-password";

    /** @param baseUrl the public address of the web app, without a trailing slash */
    static PasswordResetEmail of(String personName, String baseUrl, String token) {
        String link = baseUrl + RESET_PATH + "#" + token;
        String greeting = "Hi " + personName + ",";
        String intro = "Somebody asked to reset the password of your CRM account.";
        String step = "Choose a new password with this link. Everywhere you are signed in, you will be signed out.";
        String expiry = "The link works once and for 1 hour. If you did not ask for it, ignore this email: your"
                + " password stays as it is.";
        String footer = "This email is not monitored.";
        return new PasswordResetEmail(
                "Reset your CRM password",
                greeting + "\n\n" + intro + "\n\n" + step + "\n" + link + "\n\n" + expiry + "\n\n" + footer + "\n",
                ButtonEmail.html(greeting, intro, step, "Choose a new password", link, expiry, footer));
    }
}
