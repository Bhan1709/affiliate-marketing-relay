package com.relay.reporting;

import java.io.IOException;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import tools.jackson.databind.ObjectMapper;

/**
 * Keeps the open SSE connections and fans each live event out to the ones
 * watching that program. Events are published after the surrounding database
 * transaction commits, so the inspector never shows a sale that was rolled back.
 */
@Component
public class LiveEvents {

    private final List<Subscriber> subscribers = new CopyOnWriteArrayList<>();
    private final ObjectMapper json;

    public LiveEvents(ObjectMapper json) {
        this.json = json;
    }

    /** Opens a stream. A null programId means "every program". */
    public SseEmitter subscribe(Long programId) {
        SseEmitter emitter = new SseEmitter(0L);
        Subscriber subscriber = new Subscriber(programId, emitter);
        subscribers.add(subscriber);
        Runnable remove = () -> subscribers.remove(subscriber);
        emitter.onCompletion(remove);
        emitter.onTimeout(remove);
        emitter.onError(failure -> remove.run());

        Map<String, Object> hello = new LinkedHashMap<>();
        hello.put("connectedAt", Instant.now().toString());
        send(subscriber, "ready", hello);
        return emitter;
    }

    /** Sends after the active transaction commits, or immediately when there is none. */
    public void publishAfterCommit(LiveEvent event) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    broadcast(event);
                }
            });
        } else {
            broadcast(event);
        }
    }

    public void broadcast(LiveEvent event) {
        for (Subscriber subscriber : subscribers) {
            if (subscriber.programId() == null || subscriber.programId() == event.programId()) {
                send(subscriber, event.type(), event);
            }
        }
    }

    /** Keeps idle connections alive through proxies that close quiet sockets. */
    @Scheduled(fixedDelayString = "${relay.live.heartbeat-ms:15000}")
    public void heartbeat() {
        for (Subscriber subscriber : subscribers) {
            synchronized (subscriber) {
                try {
                    subscriber.emitter().send(SseEmitter.event().comment("keep-alive"));
                } catch (IOException | IllegalStateException failure) {
                    subscribers.remove(subscriber);
                }
            }
        }
    }

    private void send(Subscriber subscriber, String eventName, Object payload) {
        String body;
        try {
            body = json.writeValueAsString(payload);
        } catch (Exception failure) {
            return;
        }
        synchronized (subscriber) {
            try {
                subscriber.emitter().send(SseEmitter.event().name(eventName).data(body));
            } catch (IOException | IllegalStateException failure) {
                subscribers.remove(subscriber);
            }
        }
    }

    /** Visible for tests: closes every stream so MockMvc can finish the request. */
    public void completeAll() {
        List.copyOf(subscribers).forEach(subscriber -> {
            subscribers.remove(subscriber);
            subscriber.emitter().complete();
        });
    }

    public int subscriberCount() {
        return subscribers.size();
    }

    private record Subscriber(Long programId, SseEmitter emitter) {
    }
}
