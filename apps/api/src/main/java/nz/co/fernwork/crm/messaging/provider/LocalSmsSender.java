package nz.co.fernwork.crm.messaging.provider;

import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Used when no provider is configured (local development, tests): delivers nothing and logs only that. */
class LocalSmsSender implements SmsSender {

    private static final Logger LOG = LoggerFactory.getLogger(LocalSmsSender.class);

    @Override
    public String send(OutgoingSms sms) {
        LOG.info("SMS accepted by the local sender, not delivered");
        return "local-" + UUID.randomUUID();
    }
}
