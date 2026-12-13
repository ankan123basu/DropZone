package com.ankan.flashsale.order;

import com.ankan.flashsale.common.error.ApiException;
import com.ankan.flashsale.common.error.ErrorCode;
import com.ankan.flashsale.inventory.ReleaseResult;
import com.ankan.flashsale.inventory.Reservation;
import com.ankan.flashsale.inventory.ReservationResult;
import com.ankan.flashsale.inventory.StockService;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * The hot path. It uses Redis and the event publisher only, never Postgres, so a spike of buyers cannot
 * exhaust the database connection pool.
 */
@Service
public class PurchaseService {

    private static final Logger log = LoggerFactory.getLogger(PurchaseService.class);

    private final StockService stockService;
    private final ReservationEventPublisher publisher;

    public PurchaseService(StockService stockService, ReservationEventPublisher publisher) {
        this.stockService = stockService;
        this.publisher = publisher;
    }

    public PurchaseResponse purchase(UUID saleId, UUID userId, UUID idempotencyKey) {
        ReservationResult result = stockService.reserve(saleId, userId, idempotencyKey);
        Reservation reservation = new Reservation(result.reservationId(), saleId, userId, idempotencyKey);
        return switch (result.outcome()) {
            case RESERVED -> {
                publishOrRelease(reservation);
                yield PurchaseResponse.pending(result.reservationId());
            }
            case REPLAYED_IN_FLIGHT -> {
                republish(reservation);
                yield PurchaseResponse.pending(result.reservationId());
            }
            case REPLAYED -> PurchaseResponse.pending(result.reservationId());
            case SALE_NOT_ACTIVE -> throw new ApiException(ErrorCode.SALE_NOT_ACTIVE, "This sale is not open.");
            case LIMIT_REACHED -> throw new ApiException(
                    ErrorCode.LIMIT_REACHED, "You have already bought the maximum allowed in this sale.");
            case SOLD_OUT -> throw new ApiException(ErrorCode.SOLD_OUT, "This drop is sold out.");
            case NOT_ADMITTED -> throw new ApiException(
                    ErrorCode.NOT_ADMITTED, "Join the waiting room and buy when it is your turn.");
        };
    }

    private void publishOrRelease(Reservation reservation) {
        try {
            publish(reservation);
        } catch (RuntimeException publishFailure) {
            log.error("Could not publish reservation {}, releasing it", reservation.id(), publishFailure);
            try {
                // A publish that timed out may still have reached Kafka. If the worker got there first, the purchase
                // succeeded after all. Otherwise the unit is released and the worker will reject the late event.
                if (stockService.releaseIfUnclaimed(reservation) == ReleaseResult.CLAIMED) {
                    return;
                }
            } catch (RuntimeException releaseFailure) {
                // The reservation is still in flight, so the recovery job will publish it later.
                log.error("Could not release reservation {}", reservation.id(), releaseFailure);
            }
            throw purchaseUnavailable();
        }
    }

    /**
     * Sends the event again in case the first attempt never did. Consumers ignore a reservation that already has an
     * order, so a duplicate is harmless.
     *
     * <p>Unlike a first attempt, a failure here must not release the unit: the first event may have been sent, and
     * its order would then be for a unit that has gone back on sale.
     */
    private void republish(Reservation reservation) {
        try {
            publish(reservation);
        } catch (RuntimeException publishFailure) {
            log.error("Could not republish reservation {}", reservation.id(), publishFailure);
            throw purchaseUnavailable();
        }
    }

    private void publish(Reservation reservation) {
        publisher.publish(new ReservationCreated(reservation, 1));
    }

    private static ApiException purchaseUnavailable() {
        return new ApiException(
                ErrorCode.SERVICE_UNAVAILABLE, "Your purchase could not be completed. Please try again.");
    }
}
