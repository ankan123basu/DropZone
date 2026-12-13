package com.ankan.flashsale.sale;

import com.ankan.flashsale.common.error.ApiException;
import com.ankan.flashsale.common.error.ErrorCode;
import com.ankan.flashsale.common.role.ApiOnly;
import com.ankan.flashsale.inventory.StockService;
import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Pushes live stock to browsers with Server-Sent Events.
 *
 * <p>One timer reads each watched sale from Redis once per tick and shares the result, so the load on Redis depends
 * on the number of sales, not on the number of people watching. A subscriber gets an event only when something changed.
 */
@Component
@ApiOnly
public class StockStream {

    private static final Logger log = LoggerFactory.getLogger(StockStream.class);

    private final SaleService saleService;
    private final StockService stockService;
    private final StockStreamProperties properties;
    private final Clock clock;

    private final Set<Subscriber> subscribers = ConcurrentHashMap.newKeySet();
    /** Saves a database read for everyone who opens the stream of a sale that someone already watches. */
    private final Map<UUID, SaleResponse> watchedSales = new ConcurrentHashMap<>();
    // Sending blocks on a slow connection. Each send has a cheap thread of its own, so it delays nobody else.
    private final ExecutorService senders = Executors.newVirtualThreadPerTaskExecutor();
    private volatile boolean closing;

    public StockStream(
            SaleService saleService, StockService stockService, StockStreamProperties properties, Clock clock) {
        this.saleService = saleService;
        this.stockService = stockService;
        this.properties = properties;
        this.clock = clock;
    }

    public SseEmitter subscribe(UUID saleId) {
        // The limit is approximate: a few requests may pass it together. It only has to protect memory and sockets.
        if (closing || subscribers.size() >= properties.maxSubscribers()) {
            throw new ApiException(ErrorCode.SERVICE_UNAVAILABLE, "Live stock is not available right now.");
        }
        SaleResponse sale = watchedSales.computeIfAbsent(saleId, saleService::get);
        // Browsers reconnect by themselves when the connection ends, so a limited lifetime costs nothing and gets rid
        // of connections that died without a word.
        SseEmitter emitter = new SseEmitter(properties.connectionTimeout().toMillis());
        Subscriber subscriber = new Subscriber(sale, emitter);
        emitter.onCompletion(() -> subscribers.remove(subscriber));
        emitter.onError(ex -> subscribers.remove(subscriber));
        emitter.onTimeout(emitter::complete);
        subscribers.add(subscriber);
        return emitter;
    }

    @Scheduled(fixedRateString = "${dropzone.stock-stream.interval}")
    void tick() {
        Instant now = clock.instant();
        Map<UUID, StockUpdate> updates = new HashMap<>();
        for (Subscriber subscriber : subscribers) {
            StockUpdate update;
            try {
                update = updates.computeIfAbsent(subscriber.sale.id(), id -> currentState(subscriber.sale, now));
            } catch (RuntimeException ex) {
                log.warn("Skipped a live stock update: {}", ex.getMessage());
                return;
            }
            if (subscriber.needs(update, now) && subscriber.sending.compareAndSet(false, true)) {
                senders.execute(() -> send(subscriber, update, now));
            }
        }
        watchedSales.keySet().retainAll(updates.keySet());
    }

    /** Open streams never end by themselves, so without this a graceful shutdown would wait for its full timeout. */
    @EventListener(ContextClosedEvent.class)
    void closeAll() {
        closing = true;
        subscribers.forEach(subscriber -> subscriber.emitter.complete());
    }

    @PreDestroy
    void stopSenders() {
        senders.shutdownNow();
    }

    int subscriberCount() {
        return subscribers.size();
    }

    private StockUpdate currentState(SaleResponse sale, Instant now) {
        SaleStatus status = now.isBefore(sale.startsAt()) ? SaleStatus.SCHEDULED
                : now.isBefore(stockService.endsAt(sale.id()).orElse(sale.endsAt())) ? SaleStatus.LIVE : SaleStatus.ENDED;
        OptionalInt stock = stockService.remaining(sale.id());
        if (stock.isPresent()) {
            return new StockUpdate(stock.getAsInt(), status);
        }
        // Before warm-up the sale is not in Redis yet, and nothing can have been sold.
        return new StockUpdate(status == SaleStatus.SCHEDULED ? sale.totalStock() : null, status);
    }

    private void send(Subscriber subscriber, StockUpdate update, Instant now) {
        try {
            if (update.equals(subscriber.lastUpdate)) {
                // Keeps proxies from closing a quiet connection, and shows us when the browser is gone.
                subscriber.emitter.send(SseEmitter.event().comment("keep-alive"));
            } else {
                subscriber.emitter.send(SseEmitter.event().name("stock").data(update, MediaType.APPLICATION_JSON));
            }
            subscriber.lastUpdate = update;
            subscriber.lastSentAt = now;
        } catch (IOException | IllegalStateException ex) {
            // The browser left. The servlet container finishes the request itself.
            subscribers.remove(subscriber);
        } finally {
            subscriber.sending.set(false);
        }
    }

    private final class Subscriber {

        private final SaleResponse sale;
        private final SseEmitter emitter;
        /** While true, newer updates are skipped. The next tick sends the latest state, so nothing piles up. */
        private final AtomicBoolean sending = new AtomicBoolean();
        private volatile StockUpdate lastUpdate;
        private volatile Instant lastSentAt = Instant.EPOCH;

        private Subscriber(SaleResponse sale, SseEmitter emitter) {
            this.sale = sale;
            this.emitter = emitter;
        }

        private boolean needs(StockUpdate update, Instant now) {
            return !update.equals(lastUpdate) || !now.isBefore(lastSentAt.plus(properties.heartbeat()));
        }
    }
}
