package com.ankan.flashsale.payment;

import com.ankan.flashsale.common.messaging.EventCodec;
import com.ankan.flashsale.common.messaging.EventEnvelope;
import com.ankan.flashsale.common.messaging.Topics;
import com.ankan.flashsale.common.role.WorkerOnly;
import com.ankan.flashsale.inventory.ReleaseResult;
import com.ankan.flashsale.inventory.StockService;
import com.ankan.flashsale.order.OrderEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/** Puts the units of expired orders back on sale. The release script ignores a repeated event. */
@Component
@WorkerOnly
public class ExpiredOrderConsumer {

    private static final Logger log = LoggerFactory.getLogger(ExpiredOrderConsumer.class);

    private final EventCodec codec;
    private final StockService stockService;

    public ExpiredOrderConsumer(EventCodec codec, StockService stockService) {
        this.codec = codec;
        this.stockService = stockService;
    }

    @KafkaListener(topics = Topics.ORDERS_EVENTS, groupId = "stock-release")
    public void onOrderEvent(String message) {
        EventEnvelope event = codec.decode(message);
        if (!OrderEvent.EXPIRED.equals(event.eventType())) {
            return;
        }
        OrderEvent order = codec.payload(event, OrderEvent.class);
        ReleaseResult result = stockService.release(order.saleId(), order.userId(), order.reservationId());
        log.debug("Unit of expired order {}: {}", order.orderId(), result);
    }
}
