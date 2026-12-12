package com.ankan.flashsale.common.messaging;

public final class Topics {

    public static final String RESERVATIONS_CREATED = "reservations.created";
    public static final String ORDERS_EVENTS = "orders.events";

    /** Messages that could not be processed go to a topic with the same name plus this suffix. */
    public static final String DLT_SUFFIX = ".DLT";

    private Topics() {
    }
}
