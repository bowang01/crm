package nz.co.fernwork.crm.messaging.mailbox;

import java.io.IOException;
import java.net.ConnectException;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketAddress;
import java.net.UnknownHostException;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import javax.net.SocketFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Keeps the mailbox connection to the public internet (docs/adr/0018). The servers come from a settings manager,
 * so without this a business could make the CRM connect to its own network: the database, the other containers
 * on the shared VPS or a cloud metadata address. Only mail ports and names that resolve to public addresses are
 * accepted. The address is checked again on every connection, in the socket Jakarta Mail connects with, so a name
 * that later resolves elsewhere is refused too. The configured local test servers (GreenMail) are exempt.
 */
@Component
class MailHostGuard {

    static final Set<Integer> IMAP_PORTS = Set.of(993, 143);
    static final Set<Integer> SMTP_PORTS = Set.of(465, 587, 25, 2525);

    private final Set<String> trustedHosts;
    private final SocketFactory socketFactory = new GuardedSocketFactory();

    MailHostGuard(@Value("${crm.mailbox.trusted-hosts:}") String trustedHosts) {
        // Only for a local test server (GreenMail); empty in production
        this.trustedHosts = Arrays.stream(trustedHosts.split("[,\\s]+"))
                .map(host -> host.strip().toLowerCase(Locale.ROOT))
                .filter(host -> !host.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
    }

    /** A configured local test server: any port, and its own certificate is trusted. */
    boolean trusted(String host) {
        return trustedHosts.contains(host.toLowerCase(Locale.ROOT));
    }

    /** Throws HOST_NOT_ALLOWED unless both servers are mail ports on public names. */
    void check(MailServerSettings settings) {
        check(settings.imapHost(), settings.imapPort(), IMAP_PORTS);
        check(settings.smtpHost(), settings.smtpPort(), SMTP_PORTS);
    }

    private void check(String host, int port, Set<Integer> ports) {
        if (trusted(host)) {
            return;
        }
        if (!ports.contains(port) || !publicName(host)) {
            throw new MailServerException(MailServerException.HOST_NOT_ALLOWED);
        }
        InetAddress[] addresses;
        try {
            addresses = InetAddress.getAllByName(host);
        } catch (UnknownHostException e) {
            throw new MailServerException(MailServerException.HOST_UNREACHABLE);
        }
        if (!Arrays.stream(addresses).allMatch(MailHostGuard::publicAddress)) {
            throw new MailServerException(MailServerException.HOST_NOT_ALLOWED);
        }
    }

    /** The factory for Jakarta Mail's {@code mail.<protocol>.socketFactory}; TLS is still added by Jakarta Mail. */
    SocketFactory socketFactory() {
        return socketFactory;
    }

    /** A name with at least one dot that is not an IP address written out. */
    static boolean publicName(String host) {
        return host.contains(".") && !host.matches("[0-9.]+") && !host.contains(":");
    }

    /** False for loopback, private, link-local, shared (CGNAT), multicast, unique-local and unspecified addresses. */
    static boolean publicAddress(InetAddress address) {
        if (address.isLoopbackAddress()
                || address.isAnyLocalAddress()
                || address.isLinkLocalAddress()
                || address.isSiteLocalAddress()
                || address.isMulticastAddress()) {
            return false;
        }
        byte[] bytes = address.getAddress();
        if (address instanceof Inet6Address) {
            // fc00::/7, unique local addresses
            return (bytes[0] & 0xfe) != 0xfc;
        }
        int first = bytes[0] & 0xff;
        int second = bytes[1] & 0xff;
        // 0.0.0.0/8, 100.64.0.0/10 (shared address space), 192.0.0.0/24, 198.18.0.0/15 (benchmarking), 240.0.0.0/4
        return first != 0
                && !(first == 100 && second >= 64 && second <= 127)
                && !(first == 192 && second == 0 && (bytes[2] & 0xff) == 0)
                && !(first == 198 && (second == 18 || second == 19))
                && first < 240;
    }

    /** Hands Jakarta Mail unconnected sockets that refuse to connect to a non-public address. */
    private final class GuardedSocketFactory extends SocketFactory {

        @Override
        public Socket createSocket() {
            return new GuardedSocket();
        }

        @Override
        public Socket createSocket(String host, int port) throws IOException {
            Socket socket = createSocket();
            socket.connect(new InetSocketAddress(host, port));
            return socket;
        }

        @Override
        public Socket createSocket(String host, int port, InetAddress localHost, int localPort) throws IOException {
            Socket socket = createSocket();
            socket.bind(new InetSocketAddress(localHost, localPort));
            socket.connect(new InetSocketAddress(host, port));
            return socket;
        }

        @Override
        public Socket createSocket(InetAddress host, int port) throws IOException {
            Socket socket = createSocket();
            socket.connect(new InetSocketAddress(host, port));
            return socket;
        }

        @Override
        public Socket createSocket(InetAddress address, int port, InetAddress localAddress, int localPort)
                throws IOException {
            Socket socket = createSocket();
            socket.bind(new InetSocketAddress(localAddress, localPort));
            socket.connect(new InetSocketAddress(address, port));
            return socket;
        }
    }

    private final class GuardedSocket extends Socket {

        @Override
        public void connect(SocketAddress endpoint, int timeout) throws IOException {
            if (!(endpoint instanceof InetSocketAddress target)) {
                throw new ConnectException("Not an internet address");
            }
            if (target.isUnresolved()) {
                throw new UnknownHostException("Unresolved");
            }
            if (!trusted(target.getHostString()) && !publicAddress(target.getAddress())) {
                // The message stays generic: it reaches no client, and the code mapping sees a refused connection
                throw new ConnectException("Address not allowed");
            }
            super.connect(endpoint, timeout);
        }
    }
}
