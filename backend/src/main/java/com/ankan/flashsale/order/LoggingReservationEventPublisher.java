package com.ankan.flashsale.order;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Stand-in until the Kafka publisher arrives in Phase 4. Reservations are logged and no order is created. */
@Component
class LoggingReservationEventPublisher implements ReservationEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(LoggingReservationEventPublisher.class);

    @Override
    public void publish(ReservationCreated event) {
        log.debug("Reservation created: {}", event.reservation());
    }
}
