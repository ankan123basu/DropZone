package com.ankan.flashsale.sale;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Meaning of each value is described in {@code application.yml}. */
@ConfigurationProperties("dropzone.stock-stream")
public record StockStreamProperties(
        Duration interval, Duration heartbeat, Duration connectionTimeout, int maxSubscribers) {
}
