package com.ankan.flashsale;

import com.ankan.flashsale.auth.Role;
import com.ankan.flashsale.auth.User;
import com.ankan.flashsale.auth.UserRepository;
import com.ankan.flashsale.product.Product;
import com.ankan.flashsale.product.ProductRepository;
import com.ankan.flashsale.sale.Sale;
import com.ankan.flashsale.sale.SaleLifecycleJob;
import com.ankan.flashsale.sale.SaleRepository;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;

/**
 * Base class for tests that need the API and the worker together.
 *
 * <p>Do not use {@code @MockitoBean} in subclasses. It would start a second application in the same consumer group,
 * and Kafka would hand some of the messages to that one.
 *
 * <p>The scheduled jobs run only when a test calls them, so that tests can look at the state in between.
 */
@TestPropertySource(properties = {
        "dropzone.role=all",
        "dropzone.sale.lifecycle-interval=PT1H",
        "dropzone.outbox.relay-interval=PT1H",
        "dropzone.outbox.cleanup-interval=PT1H",
        "dropzone.reconciliation.interval=PT1H",
        "dropzone.order.expiry-interval=PT1H",
        "dropzone.waiting-room.interval=PT1H",
        "dropzone.metrics.refresh-interval=PT1H",
        "dropzone.purchase.recovery-interval=PT1H"})
public abstract class AbstractWorkerTest extends AbstractIntegrationTest {

    @Autowired
    private UserRepository users;

    @Autowired
    private ProductRepository products;

    @Autowired
    private SaleRepository sales;

    @Autowired
    private SaleLifecycleJob lifecycleJob;

    protected UUID openSale(int stock, int perUserLimit) {
        Instant now = Instant.now();
        Product product = products.save(new Product("Air Zero", null, null, 1_299_900, now));
        Sale sale = sales.save(new Sale(
                product, stock, perUserLimit, now.minusSeconds(60), now.plusSeconds(3600), now));
        lifecycleJob.run();
        return sale.getId();
    }

    protected UUID createUser() {
        return createUsers(1).getFirst();
    }

    protected List<UUID> createUsers(int count) {
        return users.saveAll(IntStream.range(0, count)
                        .mapToObj(i -> new User(UUID.randomUUID() + "@example.com", "!", Role.USER, Instant.now()))
                        .toList())
                .stream().map(User::getId).toList();
    }
}
