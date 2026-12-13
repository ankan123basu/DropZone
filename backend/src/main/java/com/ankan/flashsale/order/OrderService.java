package com.ankan.flashsale.order;

import com.ankan.flashsale.common.error.ApiException;
import com.ankan.flashsale.common.error.ErrorCode;
import com.ankan.flashsale.inventory.Reservation;
import com.ankan.flashsale.outbox.Outbox;
import com.ankan.flashsale.sale.Sale;
import com.ankan.flashsale.sale.SaleRepository;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrderService {

    private final OrderRepository orders;
    private final SaleRepository sales;
    private final Outbox outbox;
    private final OrderProperties properties;
    private final Clock clock;

    public OrderService(
            OrderRepository orders, SaleRepository sales, Outbox outbox, OrderProperties properties, Clock clock) {
        this.orders = orders;
        this.sales = sales;
        this.outbox = outbox;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * Saves the order and its OrderCreated event in one transaction. Returns false if this reservation already has an
     * order, which is normal because Kafka can deliver an event more than once.
     */
    @Transactional
    public boolean create(ReservationCreated event) {
        Reservation reservation = event.reservation();
        // Events of one reservation share a partition, so they are handled one after another and this check is enough.
        // The UNIQUE constraint on reservation_id still protects the rare overlap while partitions are reassigned.
        if (orders.findByReservationId(reservation.id()).isPresent()) {
            return false;
        }
        Sale sale = sales.findWithProductById(reservation.saleId())
                .orElseThrow(() -> new IllegalStateException("Unknown sale " + reservation.saleId()));
        Order order = orders.save(newOrder(event, sale));
        outbox.add(OrderEvent.AGGREGATE, order.getId(), OrderEvent.CREATED, OrderEvent.from(order));
        return true;
    }

    /**
     * Makes sure that a reservation whose event could not be processed never gets an active order. The CANCELLED order
     * takes the reservation's unique slot, so even a late duplicate of the event cannot create a real one.
     *
     * @return true if the unit may go back on sale, false if an active order exists
     */
    @Transactional
    public boolean cancelReservation(ReservationCreated event) {
        Reservation reservation = event.reservation();
        Optional<Order> existing = orders.findByReservationId(reservation.id());
        if (existing.isPresent()) {
            // CANCELLED means an earlier attempt got this far and then stopped before releasing the unit.
            return existing.get().getStatus() == OrderStatus.CANCELLED;
        }
        sales.findWithProductById(reservation.saleId()).ifPresent(sale -> {
            Order order = newOrder(event, sale);
            order.cancel();
            orders.save(order);
        });
        return true;
    }

    @Transactional(readOnly = true)
    public boolean hasOrder(UUID reservationId) {
        return orders.findByReservationId(reservationId).isPresent();
    }

    @Transactional(readOnly = true)
    public List<OrderResponse> findRecent(UUID userId) {
        return toResponses(orders.findTop50ByUserIdOrderByCreatedAtDesc(userId));
    }

    @Transactional(readOnly = true)
    public OrderResponse get(UUID orderId, UUID userId) {
        // Another user's order gives the same 404 as a missing one, so the reply does not reveal that it exists.
        return orders.findByIdAndUserId(orderId, userId)
                .map(order -> toResponses(List.of(order)).getFirst())
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "Order not found."));
    }

    private List<OrderResponse> toResponses(List<Order> found) {
        // One query for all product names instead of one per order
        Map<UUID, String> productNames = sales
                .findAllWithProductByIdIn(found.stream().map(Order::getSaleId).collect(Collectors.toSet())).stream()
                .collect(Collectors.toMap(Sale::getId, sale -> sale.getProduct().getName()));
        return found.stream()
                .map(order -> OrderResponse.from(
                        order, productNames.get(order.getSaleId()), properties.reservationTtl()))
                .toList();
    }

    private Order newOrder(ReservationCreated event, Sale sale) {
        // The price comes from the database and never from the event or the client.
        long amountPaise = Math.multiplyExact(sale.getProduct().getPricePaise(), event.quantity());
        Reservation reservation = event.reservation();
        return new Order(
                reservation.id(), sale.getId(), reservation.userId(), event.quantity(), amountPaise, clock.instant());
    }
}
