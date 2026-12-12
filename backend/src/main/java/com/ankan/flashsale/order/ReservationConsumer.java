package com.ankan.flashsale.order;

import com.ankan.flashsale.common.messaging.EventCodec;
import com.ankan.flashsale.common.messaging.Topics;
import com.ankan.flashsale.common.role.WorkerOnly;
import com.ankan.flashsale.inventory.ReleaseResult;
import com.ankan.flashsale.inventory.Reservation;
import com.ankan.flashsale.inventory.StockService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/** Turns reservations into orders. Retries and dead letters are configured in {@code KafkaConfig}. */
@Component
@WorkerOnly
public class ReservationConsumer {

    private static final Logger log = LoggerFactory.getLogger(ReservationConsumer.class);

    private final EventCodec codec;
    private final StockService stockService;
    private final OrderService orderService;

    public ReservationConsumer(EventCodec codec, StockService stockService, OrderService orderService) {
        this.codec = codec;
        this.stockService = stockService;
        this.orderService = orderService;
    }

    @KafkaListener(topics = Topics.RESERVATIONS_CREATED, groupId = "order-service")
    public void createOrder(String message) {
        ReservationCreated event = decode(message);
        Reservation reservation = event.reservation();
        if (!stockService.claim(reservation)) {
            // The API could not confirm this event, told the buyer to try again and released the unit.
            log.info("Ignoring reservation {}: its unit was already released", reservation.id());
            return;
        }
        if (orderService.create(event)) {
            log.debug("Created an order for reservation {}", reservation.id());
        } else {
            log.debug("Reservation {} already has an order", reservation.id());
        }
    }

    /** Puts the unit of an unprocessable reservation back on sale, so that a bad message does not lose stock. */
    @KafkaListener(
            topics = Topics.RESERVATIONS_CREATED + Topics.DLT_SUFFIX,
            groupId = "order-service-dead-letters",
            concurrency = "1")
    public void releaseDeadLetter(String message) {
        ReservationCreated event = decode(message);
        Reservation reservation = event.reservation();
        if (mayRelease(event)) {
            ReleaseResult result = stockService.release(reservation);
            log.warn("Reservation {} could not become an order. Its unit: {}", reservation.id(), result);
        } else {
            log.info("Reservation {} has an order after all, so its unit stays sold", reservation.id());
        }
    }

    private boolean mayRelease(ReservationCreated event) {
        try {
            return orderService.cancelReservation(event);
        } catch (DataIntegrityViolationException ex) {
            // Either another thread has just created the order, or the user does not exist. In the second case Postgres
            // will never accept an order for this reservation, so the unit is free.
            return !orderService.hasOrder(event.reservation().id());
        }
    }

    private ReservationCreated decode(String message) {
        return codec.payload(codec.decode(message), ReservationCreated.class);
    }
}
