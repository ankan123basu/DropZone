package com.ankan.flashsale.order;

/** Hands a reservation over to order processing. */
public interface ReservationEventPublisher {

    /** Returns once the event is safely stored. Throws if it could not be, and the caller must then compensate. */
    void publish(ReservationCreated event);
}
