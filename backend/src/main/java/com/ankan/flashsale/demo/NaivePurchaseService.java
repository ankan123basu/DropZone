package com.ankan.flashsale.demo;

import com.ankan.flashsale.common.error.ApiException;
import com.ankan.flashsale.common.error.ErrorCode;
import com.ankan.flashsale.order.Order;
import com.ankan.flashsale.order.OrderRepository;
import com.ankan.flashsale.sale.Sale;
import com.ankan.flashsale.sale.SaleRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * <b>Deliberately broken.</b> This is the "before" half of the load-test comparison. Do not copy it.
 *
 * <p>It counts the orders, compares the count with the stock, then inserts. Between the count and the insert,
 * any number of other requests can read the same count and also decide that a unit is left, so the sale
 * oversells. No sleep is added to force this; ordinary concurrency is enough.
 *
 * <p>Adding {@code @Transactional} would not fix it. At Postgres's default READ COMMITTED level a transaction
 * cannot see the uncommitted inserts of others, so two buyers can still both pass the check.
 */
@Service
@Profile("naive")
public class NaivePurchaseService {

    /** Every naive order belongs to this user, because this profile exists before and without login. */
    static final UUID LOAD_TEST_BUYER = UUID.fromString("00000000-0000-0000-0000-000000000001");

    public record Result(int totalStock, long orders, long oversold) {
    }

    private final SaleRepository sales;
    private final OrderRepository orders;
    private final JdbcClient jdbc;
    private final Clock clock;

    public NaivePurchaseService(SaleRepository sales, OrderRepository orders, JdbcClient jdbc, Clock clock) {
        this.sales = sales;
        this.orders = orders;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @EventListener(ApplicationReadyEvent.class)
    void createLoadTestBuyer() {
        // '!' is not a valid BCrypt hash, so nobody can log in as this user.
        jdbc.sql("""
                        INSERT INTO users (id, email, password_hash, role)
                        VALUES (:id, 'load-test-buyer@dropzone.invalid', '!', 'USER')
                        ON CONFLICT DO NOTHING""")
                .param("id", LOAD_TEST_BUYER)
                .update();
    }

    public UUID purchase(UUID saleId) {
        Sale sale = findSale(saleId);
        Instant now = clock.instant();
        if (!sale.isOpenAt(now)) {
            throw new ApiException(ErrorCode.SALE_NOT_ACTIVE, "This sale is not open.");
        }
        if (orders.countBySaleId(saleId) >= sale.getTotalStock()) {
            throw new ApiException(ErrorCode.SOLD_OUT, "This drop is sold out.");
        }
        // The bug: the count above may already be out of date here.
        Order order = new Order(
                UUID.randomUUID(), saleId, LOAD_TEST_BUYER, 1, sale.getProduct().getPricePaise(), now);
        return orders.save(order).getId();
    }

    public Result result(UUID saleId) {
        int stock = findSale(saleId).getTotalStock();
        long sold = orders.countBySaleId(saleId);
        return new Result(stock, sold, Math.max(0, sold - stock));
    }

    private Sale findSale(UUID saleId) {
        return sales.findWithProductById(saleId)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "Sale not found."));
    }
}
