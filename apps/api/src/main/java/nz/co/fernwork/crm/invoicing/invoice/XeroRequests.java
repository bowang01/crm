package nz.co.fernwork.crm.invoicing.invoice;

import java.util.function.Function;
import nz.co.fernwork.crm.invoicing.connection.XeroConnectionService;
import nz.co.fernwork.crm.invoicing.connection.XeroConnectionService.Access;
import nz.co.fernwork.crm.invoicing.provider.XeroException;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.springframework.stereotype.Component;

/** Calls Xero during a request of a member, with a working token. Never inside a database transaction. */
@Component
class XeroRequests {

    private final XeroConnectionService xeroConnectionService;

    XeroRequests(XeroConnectionService xeroConnectionService) {
        this.xeroConnectionService = xeroConnectionService;
    }

    /**
     * Runs a call with a working token. A token that is refused is renewed once: it may just have ended. Xero did
     * nothing for a refused token, so the call can be made again.
     */
    <T> T call(Function<Access, T> call) {
        Access access = access();
        try {
            return call.apply(access);
        } catch (XeroException e) {
            if (!e.authFailed()) {
                throw e;
            }
        }
        xeroConnectionService.dropAccessToken(access.token());
        return call.apply(access());
    }

    /** Trouble with something the member asked for, as an error they can read. */
    static CrmException forMember(XeroException e) {
        return new CrmException(
                e.authFailed()
                        ? ErrorCode.XERO_RECONNECT_NEEDED
                        : e.retryable() ? ErrorCode.XERO_UNAVAILABLE : ErrorCode.XERO_REFUSED);
    }

    private Access access() {
        Access access = xeroConnectionService.accessFor();
        if (access.kind() != Access.Kind.READY) {
            throw new XeroException(XeroException.AUTH, false);
        }
        return access;
    }
}
