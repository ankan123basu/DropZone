package com.ankan.flashsale.queue;

import com.ankan.flashsale.auth.AuthenticatedUser;
import com.ankan.flashsale.auth.CurrentUser;
import com.ankan.flashsale.common.role.ApiOnly;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@ApiOnly
@RequestMapping("/api/sales/{saleId}/queue")
public class WaitingRoomController {

    private final WaitingRoom waitingRoom;

    public WaitingRoomController(WaitingRoom waitingRoom) {
        this.waitingRoom = waitingRoom;
    }

    @PostMapping
    public QueueStatus join(@PathVariable UUID saleId, @CurrentUser AuthenticatedUser user) {
        return waitingRoom.join(saleId, user.id());
    }

    @GetMapping("/status")
    public QueueStatus status(@PathVariable UUID saleId, @CurrentUser AuthenticatedUser user) {
        return waitingRoom.status(saleId, user.id());
    }
}
