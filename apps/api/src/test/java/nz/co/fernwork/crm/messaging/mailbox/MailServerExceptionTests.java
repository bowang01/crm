package nz.co.fernwork.crm.messaging.mailbox;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.mail.AuthenticationFailedException;
import jakarta.mail.MessagingException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import javax.net.ssl.SSLHandshakeException;
import org.junit.jupiter.api.Test;

class MailServerExceptionTests {

    @Test
    void theCauseGivesTheCode() {
        assertThat(MailServerException.of(new AuthenticationFailedException("[AUTH] no"))
                        .code())
                .isEqualTo(MailServerException.AUTH_FAILED);
        assertThat(MailServerException.of(new MessagingException("x", new SocketTimeoutException()))
                        .code())
                .isEqualTo(MailServerException.TIMEOUT);
        assertThat(MailServerException.of(new MessagingException("x", new UnknownHostException("h")))
                        .code())
                .isEqualTo(MailServerException.HOST_UNREACHABLE);
        assertThat(MailServerException.of(new MessagingException("x", new SSLHandshakeException("h")))
                        .code())
                .isEqualTo(MailServerException.TLS_REQUIRED);
        assertThat(MailServerException.of(new MessagingException("STARTTLS is required but host does not support it"))
                        .code())
                .isEqualTo(MailServerException.TLS_REQUIRED);
        assertThat(MailServerException.of(new MessagingException("odd")).code())
                .isEqualTo(MailServerException.SERVER_ERROR);
    }

    @Test
    void onlyARefusedPasswordNeedsAReconnect() {
        assertThat(new MailServerException(MailServerException.AUTH_FAILED).authentication())
                .isTrue();
        assertThat(new MailServerException(MailServerException.TIMEOUT).authentication())
                .isFalse();
    }

    @Test
    void theServersTextIsNotKept() {
        MailServerException e = MailServerException.of(new AuthenticationFailedException("user kim@x refused"));

        assertThat(e.getMessage()).isEqualTo(MailServerException.AUTH_FAILED);
        assertThat(e.getCause()).isNull();
    }
}
