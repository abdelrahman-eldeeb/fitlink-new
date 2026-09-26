package com.example.fitlink.common.realtime;

import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Live push to signed-in devices: one server-sent-event stream per device
 * session, events addressed by user.
 *
 * <h2>What it is for</h2>
 * A package message reaches the other person the instant it is committed
 * (owner, 2026-09-26), and any notification lights the bell at once instead of
 * on the next poll. The events carry only what the recipient is already
 * entitled to see — their own copy of a message, or "you have a notification";
 * nothing is looked up or authorised here, the sender of an event decides who
 * it is for.
 *
 * <h2>Sessions</h2>
 * A stream is opened with the device's bearer token and belongs to that
 * {@code auth_session}. Revoking it — sign-out, sign-out everywhere,
 * suspension, a password change — closes the stream at once
 * ({@link #closeSession}, {@link #closeUser}); every stream also times out after
 * {@link #STREAM_LIFETIME}, and reconnecting goes through authentication again.
 *
 * <h2>After commit, never before</h2>
 * {@link #publishAfterCommit} holds an event until the transaction that
 * produced it commits, and drops it if it rolls back — so nobody is ever told
 * about a message that does not exist.
 *
 * <p><b>Known limit — per instance.</b> Streams live in this JVM, so with two
 * backend instances an event only reaches devices connected to the one that
 * produced it. Correct for the single-instance deployment; a second instance
 * needs a shared channel (Postgres LISTEN/NOTIFY or Redis) behind
 * {@link #publish}. The apps also re-sync over plain HTTP whenever a stream
 * (re)connects, and keep a slow poll, so nothing is lost — only late.
 */
@Slf4j
@Component
public class LiveEventHub {

    /** Short enough that a stream never outlives the checks made when it was
     *  opened by much; long enough that reconnects are rare. */
    static final Duration STREAM_LIFETIME = Duration.ofMinutes(10);

    /** A user with more open devices than this is almost certainly a leak or a
     *  script; the oldest stream is closed to make room. */
    static final int MAX_STREAMS_PER_USER = 10;

    private record Stream(Long sessionId, SseEmitter emitter) {}

    private final Map<Long, List<Stream>> byUser = new ConcurrentHashMap<>();

    /** Opens a stream for this device. The first event, {@code ready}, tells
     *  the app it is connected and should re-sync what it may have missed. */
    public SseEmitter subscribe(Long userId, Long sessionId) {
        SseEmitter emitter = new SseEmitter(STREAM_LIFETIME.toMillis());
        Stream stream = new Stream(sessionId, emitter);
        List<Stream> streams = byUser.computeIfAbsent(userId, k -> new CopyOnWriteArrayList<>());
        streams.add(stream);
        while (streams.size() > MAX_STREAMS_PER_USER) {
            Stream oldest = streams.remove(0);
            oldest.emitter().complete();
        }
        Runnable remove = () -> remove(userId, stream);
        emitter.onCompletion(remove);
        emitter.onTimeout(() -> { remove.run(); emitter.complete(); });
        emitter.onError(e -> remove.run());
        send(userId, stream, SseEmitter.event().name("ready").data(Map.of("ok", true), MediaType.APPLICATION_JSON));
        return emitter;
    }

    /** Sends now to every open stream of this user. */
    public void publish(Long userId, String event, Object data) {
        if (userId == null) return;
        List<Stream> streams = byUser.get(userId);
        if (streams == null) return;
        for (Stream s : streams) {
            send(userId, s, SseEmitter.event().name(event).data(data, MediaType.APPLICATION_JSON));
        }
    }

    /** Sends once the current transaction commits; nothing if it rolls back.
     *  Outside a transaction, sends now. */
    public void publishAfterCommit(Long userId, String event, Object data) {
        if (userId == null) return;
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            publish(userId, event, data);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                // Past the commit, nothing may fail the request: the data is
                // saved, and a push is only a courtesy the app re-syncs without.
                try {
                    publish(userId, event, data);
                } catch (RuntimeException e) {
                    log.debug("Live push to user {} failed", userId, e);
                }
            }
        });
    }

    /** The device's session was revoked: its stream stops now. */
    public void closeSession(Long sessionId) {
        byUser.forEach((userId, streams) -> streams.stream()
                .filter(s -> Objects.equals(s.sessionId(), sessionId))
                .forEach(s -> { remove(userId, s); s.emitter().complete(); }));
    }

    /** Every session of this user was revoked. */
    public void closeUser(Long userId) {
        List<Stream> streams = byUser.remove(userId);
        if (streams != null) streams.forEach(s -> s.emitter().complete());
    }

    /**
     * A comment line every 25 s: keeps idle proxies from cutting the stream and
     * finds dead connections (the write fails). Runs on every instance by
     * design — each one heartbeats its own streams — so no SchedulerLock.
     */
    @Scheduled(fixedRate = 25_000)
    public void heartbeat() {
        byUser.forEach((userId, streams) -> streams.forEach(s ->
                send(userId, s, SseEmitter.event().comment("hb"))));
    }

    /** Closes every stream. For the integration suite, which restarts ids
     *  between tests — a stream left from one test would otherwise belong to
     *  the next test's user with the same id. */
    public void closeAll() {
        byUser.keySet().forEach(this::closeUser);
    }

    /** Open streams, for tests. */
    int openStreams(Long userId) {
        List<Stream> streams = byUser.get(userId);
        return streams == null ? 0 : streams.size();
    }

    private void send(Long userId, Stream stream, SseEmitter.SseEventBuilder event) {
        try {
            stream.emitter().send(event);
        } catch (IOException | RuntimeException e) {
            // The device went away, or the stream already ended: forget it.
            // Never rethrown — a dead stream is not the sender's problem.
            remove(userId, stream);
            try {
                stream.emitter().completeWithError(e);
            } catch (RuntimeException ignored) {
                // already finished
            }
        }
    }

    private void remove(Long userId, Stream stream) {
        List<Stream> streams = byUser.get(userId);
        if (streams == null) return;
        streams.remove(stream);
        if (streams.isEmpty()) byUser.remove(userId, streams);
    }
}
