package com.ankan.flashsale.inventory;

/** These names are returned by {@code release_stock.lua}. */
public enum ReleaseResult {
    /** The unit is back on sale. */
    RELEASED,
    /** An earlier call already put this unit back. */
    ALREADY_RELEASED,
    /** The worker has claimed the reservation, so its order exists or is being created. Nothing was changed. */
    CLAIMED,
    /** The sale's data is not in Redis. Nothing was changed. */
    SALE_NOT_LOADED
}
