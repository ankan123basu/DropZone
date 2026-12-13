package com.ankan.flashsale.order;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** {@code reservationTtl} is how long a buyer has to pay before the unit goes back on sale. */
@ConfigurationProperties("dropzone.order")
public record OrderProperties(Duration reservationTtl, Duration expiryInterval) {
}
