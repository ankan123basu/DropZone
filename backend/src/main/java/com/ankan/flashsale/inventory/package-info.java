/**
 * Atomic stock reservation and release, implemented as Redis Lua scripts.
 *
 * <p>Redis runs each script to completion before any other command, so the check and the
 * decrement cannot interleave between buyers. This is what prevents overselling.
 */
package com.ankan.flashsale.inventory;
