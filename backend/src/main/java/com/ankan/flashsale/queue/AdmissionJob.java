package com.ankan.flashsale.queue;

import com.ankan.flashsale.common.role.WorkerOnly;
import com.ankan.flashsale.sale.SaleRepository;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Moves the queue of every live sale forward at a steady rate, whatever the number of people waiting. */
@Component
@WorkerOnly
public class AdmissionJob {

    private static final Logger log = LoggerFactory.getLogger(AdmissionJob.class);

    private final SaleRepository sales;
    private final WaitingRoom waitingRoom;

    public AdmissionJob(SaleRepository sales, WaitingRoom waitingRoom) {
        this.sales = sales;
        this.waitingRoom = waitingRoom;
    }

    @Scheduled(fixedRateString = "${dropzone.waiting-room.interval}")
    public void run() {
        for (UUID saleId : sales.findLiveIds()) {
            try {
                long admitted = waitingRoom.admitNextBatch(saleId);
                if (admitted > 0) {
                    log.debug("Admitted {} users to sale {}", admitted, saleId);
                }
            } catch (RuntimeException ex) {
                // The other sales must keep moving. The next run retries this one.
                log.error("Could not admit users to sale {}", saleId, ex);
            }
        }
    }
}
