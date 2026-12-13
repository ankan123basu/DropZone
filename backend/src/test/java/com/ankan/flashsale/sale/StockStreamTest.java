package com.ankan.flashsale.sale;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import com.ankan.flashsale.AbstractIntegrationTest;
import com.ankan.flashsale.common.error.ApiException;
import com.ankan.flashsale.inventory.StockService;
import com.ankan.flashsale.product.Product;
import com.ankan.flashsale.product.ProductRepository;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

/** Uses a real server and real connections, because MockMvc cannot show what happens when a browser leaves. */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "dropzone.jwt.secret=a-secret-that-only-the-tests-use-0123456789",
                "dropzone.role=api",
                "dropzone.stock-stream.interval=PT0.05S",
                "dropzone.stock-stream.heartbeat=PT0.2S"})
class StockStreamTest extends AbstractIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private StockStream stream;

    @Autowired
    private SaleService saleService;

    @Autowired
    private StockService stockService;

    @Autowired
    private ProductRepository products;

    @Autowired
    private SaleRepository sales;

    private final Instant now = Instant.now();
    private final HttpClient client = HttpClient.newHttpClient();
    private UUID saleId;

    @BeforeEach
    void createSale() {
        saleId = createSale(now.minusSeconds(60));
    }

    /** Not close(), which would wait for the open streams to end. */
    @AfterEach
    void disconnect() {
        client.shutdownNow();
    }

    @Test
    void sendsTheCurrentStockAndThenOnlyChanges() {
        stockService.warmUp(saleId, 5, 1, now.minusSeconds(60), now.plusSeconds(600), now.plusSeconds(1200));
        List<String> lines = new CopyOnWriteArrayList<>();
        open(saleId, lines);
        awaitUpdates(lines, "data: {\"stock\":5,\"status\":\"LIVE\"}");

        UUID user = UUID.randomUUID();
        admit(saleId, user);
        stockService.reserve(saleId, user, UUID.randomUUID());

        awaitUpdates(lines,
                "data: {\"stock\":5,\"status\":\"LIVE\"}", "data: {\"stock\":4,\"status\":\"LIVE\"}");
        await().untilAsserted(() -> assertThat(lines).anyMatch(line -> line.matches(": ?keep-alive")));
        awaitUpdates(lines,
                "data: {\"stock\":5,\"status\":\"LIVE\"}", "data: {\"stock\":4,\"status\":\"LIVE\"}");
        client.shutdownNow();
        // The next heartbeat fails, and the subscriber is dropped.
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(stream.subscriberCount()).isZero());
    }

    @Test
    void anUpcomingSaleShowsItsFullStockAndALostOneShowsNone() {
        UUID upcoming = createSale(now.plusSeconds(300));
        List<String> upcomingLines = new CopyOnWriteArrayList<>();
        List<String> lostLines = new CopyOnWriteArrayList<>();
        open(upcoming, upcomingLines);
        open(saleId, lostLines);

        awaitUpdates(upcomingLines, "data: {\"stock\":5,\"status\":\"SCHEDULED\"}");
        awaitUpdates(lostLines, "data: {\"stock\":null,\"status\":\"LIVE\"}");
    }

    @Test
    void anUnknownSaleIsNotFound() throws IOException, InterruptedException {
        HttpResponse<String> response =
                client.send(request(UUID.randomUUID()), HttpResponse.BodyHandlers.ofString());

        assertThat(response.statusCode()).isEqualTo(404);
    }

    @Test
    void refusesMoreSubscribersThanAllowedAndAnyDuringShutdown() {
        var limits = new StockStreamProperties(
                Duration.ofHours(1), Duration.ofHours(1), Duration.ofHours(1), 1);
        StockStream small = new StockStream(saleService, stockService, limits, Clock.systemUTC());
        small.subscribe(saleId);
        assertThatThrownBy(() -> small.subscribe(saleId)).isInstanceOf(ApiException.class);

        StockStream closed = new StockStream(saleService, stockService, limits, Clock.systemUTC());
        closed.closeAll();
        assertThatThrownBy(() -> closed.subscribe(saleId)).isInstanceOf(ApiException.class);
    }

    private UUID createSale(Instant startsAt) {
        Product product = products.save(new Product("Air Zero", null, null, 1_299_900, now));
        return sales.save(new Sale(product, 5, 1, startsAt, now.plusSeconds(600), now)).getId();
    }

    private void open(UUID sale, List<String> lines) {
        client.sendAsync(request(sale), HttpResponse.BodyHandlers.ofLines())
                .thenAccept(response -> response.body().forEach(lines::add));
    }

    private HttpRequest request(UUID sale) {
        return HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/sales/" + sale + "/stream"))
                .header("Accept", "text/event-stream").build();
    }

    private static void awaitUpdates(List<String> lines, String... expected) {
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                assertThat(lines).filteredOn(line -> line.startsWith("data:")).containsExactly(expected));
    }
}
