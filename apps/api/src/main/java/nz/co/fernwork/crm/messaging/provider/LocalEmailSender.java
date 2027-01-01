package nz.co.fernwork.crm.messaging.provider;

import java.util.UUID;
import nz.co.fernwork.crm.shared.mail.EmailSender;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Used when no provider is configured (local development, tests): delivers nothing and logs only that. */
class LocalEmailSender implements EmailSender {

    private static final Logger LOG = LoggerFactory.getLogger(LocalEmailSender.class);

    @Override
    public String send(OutgoingEmail email) {
        LOG.info("Email accepted by the local sender, not delivered");
        return "local-" + UUID.randomUUID();
    }

    @Override
    public boolean delivers() {
        return false;
    }
}
