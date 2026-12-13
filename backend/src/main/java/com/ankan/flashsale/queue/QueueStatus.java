package com.ankan.flashsale.queue;

import java.time.Instant;

/**
 * @param position      place in the queue, starting at 1. Null unless waiting.
 * @param admittedUntil when the permission to buy ends. Null unless admitted.
 * @param soldOut       the queue does not move while this is true, but unpaid orders can put units back on sale
 */
public record QueueStatus(State state, Long position, Instant admittedUntil, boolean soldOut) {

    /** These names are returned by {@code queue_position.lua}. */
    public enum State {
        NOT_QUEUED,
        WAITING,
        ADMITTED
    }
}
