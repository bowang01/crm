package nz.co.fernwork.crm.inbox.live;

import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import nz.co.fernwork.crm.shared.security.SignedOutEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * The open live inbox streams of this api instance (docs/adr/0018), in memory: at most five a member (tabs), a
 * comment every 25 seconds so proxies keep them open, closed after 30 minutes (the browser opens a new one) and when
 * the member signs out. One instance is enough for ADR 0016; more would need a shared channel.
 */
@Component
public class InboxEventHub {

    static final int MAX_PER_MEMBER = 5;
    /**
     * Short, so a changed role, a removed member or an ended session stops getting events soon: the browser opens
     * the stream again by itself, and that request is checked like any other.
     */
    static final Duration TIMEOUT = Duration.ofMinutes(5);

    static final Duration HEARTBEAT = Duration.ofSeconds(25);

    /** One open stream of a member in a tenant; inboxUser when the role may use the inbox. */
    private record Stream(UUID tenantId, UUID userId, boolean inboxUser, SseEmitter emitter) {}

    private final Map<UUID, List<Stream>> byTenant = new ConcurrentHashMap<>();
    private final ScheduledExecutorService heartbeat = Executors.newSingleThreadScheduledExecutor(runnable -> {
        Thread thread = new Thread(runnable, "inbox-events-heartbeat");
        thread.setDaemon(true);
        return thread;
    });

    InboxEventHub() {
        long every = HEARTBEAT.toSeconds();
        heartbeat.scheduleAtFixedRate(this::beat, every, every, TimeUnit.SECONDS);
    }

    /** A new stream for the member; the oldest of theirs closes when they have five already. */
    SseEmitter open(UUID tenantId, UUID userId, boolean inboxUser) {
        SseEmitter emitter = new SseEmitter(TIMEOUT.toMillis());
        Stream stream = new Stream(tenantId, userId, inboxUser, emitter);
        List<Stream> tooMany = new ArrayList<>();
        synchronized (this) {
            List<Stream> streams = byTenant.computeIfAbsent(tenantId, id -> new ArrayList<>());
            List<Stream> mine = streams.stream()
                    .filter(open -> open.userId().equals(userId))
                    .toList();
            for (int i = 0; i <= mine.size() - MAX_PER_MEMBER; i++) {
                tooMany.add(mine.get(i));
                streams.remove(mine.get(i));
            }
            streams.add(stream);
        }
        tooMany.forEach(old -> old.emitter().complete());
        emitter.onCompletion(() -> remove(stream));
        emitter.onTimeout(() -> {
            remove(stream);
            emitter.complete();
        });
        emitter.onError(error -> remove(stream));
        return emitter;
    }

    /**
     * Sends the event to the tenant's members who use the inbox and to the conversation's owner; a stream that
     * fails is dropped.
     */
    void publish(UUID tenantId, InboxEvent event, Optional<UUID> ownerId) {
        for (Stream stream : receivers(streamsOf(tenantId), ownerId)) {
            send(stream, SseEmitter.event().data(event.data(), MediaType.APPLICATION_JSON));
        }
    }

    /** How many streams of the tenant an event for this owner reaches, for tests. */
    int receivers(UUID tenantId, Optional<UUID> ownerId) {
        return receivers(streamsOf(tenantId), ownerId).size();
    }

    private static List<Stream> receivers(List<Stream> streams, Optional<UUID> ownerId) {
        return streams.stream()
                .filter(stream -> stream.inboxUser() || ownerId.equals(Optional.of(stream.userId())))
                .toList();
    }

    /** Closes every stream of the user, in all businesses. */
    @EventListener
    void signedOut(SignedOutEvent event) {
        List<Stream> closing = new ArrayList<>();
        synchronized (this) {
            for (List<Stream> streams : byTenant.values()) {
                streams.removeIf(stream -> {
                    boolean theirs = stream.userId().equals(event.userId());
                    if (theirs) {
                        closing.add(stream);
                    }
                    return theirs;
                });
            }
        }
        closing.forEach(stream -> stream.emitter().complete());
    }

    /** How many streams the member has open, for tests. */
    synchronized int streams(UUID tenantId, UUID userId) {
        return (int) byTenant.getOrDefault(tenantId, List.of()).stream()
                .filter(stream -> stream.userId().equals(userId))
                .count();
    }

    private void beat() {
        List<Stream> all;
        synchronized (this) {
            all = byTenant.values().stream().flatMap(List::stream).toList();
        }
        for (Stream stream : all) {
            send(stream, SseEmitter.event().comment("keep-alive"));
        }
    }

    private void send(Stream stream, SseEmitter.SseEventBuilder event) {
        try {
            stream.emitter().send(event);
        } catch (IOException e) {
            // The browser went away: the request is ended now, not at its time-out
            remove(stream);
            stream.emitter().completeWithError(e);
        } catch (IllegalStateException e) {
            // The stream was closed meanwhile
            remove(stream);
        }
    }

    private synchronized List<Stream> streamsOf(UUID tenantId) {
        return List.copyOf(byTenant.getOrDefault(tenantId, List.of()));
    }

    private synchronized void remove(Stream stream) {
        List<Stream> streams = byTenant.get(stream.tenantId());
        if (streams != null) {
            streams.remove(stream);
            if (streams.isEmpty()) {
                byTenant.remove(stream.tenantId());
            }
        }
    }

    @PreDestroy
    void stop() {
        heartbeat.shutdownNow();
        List<Stream> all;
        synchronized (this) {
            all = byTenant.values().stream().flatMap(List::stream).toList();
            byTenant.clear();
        }
        all.forEach(stream -> stream.emitter().complete());
    }
}
