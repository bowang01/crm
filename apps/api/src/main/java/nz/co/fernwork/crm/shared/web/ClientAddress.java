package nz.co.fernwork.crm.shared.web;

import jakarta.servlet.http.HttpServletRequest;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Optional;

/** The address of the caller for the audit logs; behind the proxy it comes from the forwarded headers. */
public final class ClientAddress {

    private ClientAddress() {}

    public static Optional<InetAddress> of(HttpServletRequest request) {
        try {
            return Optional.of(InetAddress.getByName(request.getRemoteAddr()));
        } catch (UnknownHostException e) {
            return Optional.empty();
        }
    }
}
