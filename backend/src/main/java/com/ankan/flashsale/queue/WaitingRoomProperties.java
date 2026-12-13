package com.ankan.flashsale.queue;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Every {@code interval}, up to {@code batchSize} users are admitted and may buy for {@code admissionTtl}. */
@ConfigurationProperties("dropzone.waiting-room")
public record WaitingRoomProperties(int batchSize, Duration interval, Duration admissionTtl) {
}
