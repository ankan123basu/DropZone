/**
 * Purchase API, the order entity, and the Kafka consumers that turn reservations into orders.
 *
 * <p>The purchase path never touches Postgres. Orders are written asynchronously by the worker role.
 */
package com.ankan.flashsale.order;
