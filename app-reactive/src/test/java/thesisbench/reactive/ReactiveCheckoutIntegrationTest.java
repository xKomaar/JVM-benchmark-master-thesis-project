package thesisbench.reactive;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import thesisbench.contracts.CheckoutRequest;
import thesisbench.contracts.CheckoutResponse;
import thesisbench.migrations.DbMigrationRunner;
import thesisbench.upstreammock.UpstreamMockApplication;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.MediaType.APPLICATION_JSON;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureWebTestClient
@ActiveProfiles("dev")
@Testcontainers
class ReactiveCheckoutIntegrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRESQL = new PostgreSQLContainer<>("postgres:17")
            .withDatabaseName("thesisbench")
            .withUsername("thesis")
            .withPassword("thesis");

    private static ConfigurableApplicationContext upstreamMockContext;
    private static String upstreamBaseUrl;

    @Autowired
    private WebTestClient webTestClient;

    @Autowired
    private DatabaseClient databaseClient;

    @DynamicPropertySource
    static void overrideProperties(DynamicPropertyRegistry registry) {
        ensureUpstreamMockStarted();
        registry.add(
                "spring.r2dbc.url",
                () -> "r2dbc:postgresql://%s:%d/%s".formatted(
                        POSTGRESQL.getHost(),
                        POSTGRESQL.getMappedPort(5432),
                        POSTGRESQL.getDatabaseName()
                )
        );
        registry.add("spring.r2dbc.username", POSTGRESQL::getUsername);
        registry.add("spring.r2dbc.password", POSTGRESQL::getPassword);
        registry.add("app.upstream.base-url", () -> upstreamBaseUrl);
    }

    @BeforeAll
    static void migrateDatabase() {
        DbMigrationRunner.migrate(
                POSTGRESQL.getJdbcUrl(),
                POSTGRESQL.getUsername(),
                POSTGRESQL.getPassword()
        );
    }

    @AfterAll
    static void stopUpstreamMock() {
        if (upstreamMockContext != null) {
            upstreamMockContext.close();
            upstreamMockContext = null;
            upstreamBaseUrl = null;
        }
    }

    @BeforeEach
    void resetDatabaseState() {
        databaseClient.sql("DELETE FROM order_items")
                .fetch()
                .rowsUpdated()
                .then(databaseClient.sql("DELETE FROM orders")
                        .fetch()
                        .rowsUpdated())
                .then(databaseClient.sql("""
                                UPDATE carts
                                SET status = 'OPEN',
                                    updated_at = NOW()
                                WHERE (id BETWEEN 1001 AND 1500)
                                   OR id IN (1601, 1603)
                                """)
                        .fetch()
                        .rowsUpdated())
                .then(databaseClient.sql("""
                                UPDATE carts
                                SET status = 'CLOSED',
                                    updated_at = NOW()
                                WHERE id = 1602
                                """)
                        .fetch()
                        .rowsUpdated())
                .block();
    }

    @Test
    void shouldCheckoutAndPersistOrder() {
        CheckoutResponse response = checkout(1, 1001, "PLN");

        assertThat(response.customerId()).isEqualTo(1);
        assertThat(response.cartId()).isEqualTo(1001);
        assertThat(response.currency()).isEqualTo("PLN");
        assertThat(response.status()).isEqualTo("CREATED");
        assertThat(response.shippingMethod()).isEqualTo("COURIER");
        assertThat(response.estimatedDays()).isEqualTo(2);
        assertThat(response.itemCount()).isEqualTo(7);
        assertThat(response.lines()).hasSize(4);
        assertThat(response.threadModel()).isEqualTo("reactive");
        assertThat(response.orderSignature()).isNotBlank();
        assertThat(orderCountForCart(1001)).isEqualTo(1);
        assertThat(orderItemCountForCart(1001)).isEqualTo(4);
        assertThat(cartStatus(1001)).isEqualTo("CHECKED_OUT");
    }

    @Test
    void shouldReturnNotFoundForMissingCustomerOrCart() {
        webTestClient.post()
                .uri("/orders/checkout")
                .bodyValue(new CheckoutRequest(999, 1001, "PLN"))
                .exchange()
                .expectStatus().isNotFound();

        webTestClient.post()
                .uri("/orders/checkout")
                .bodyValue(new CheckoutRequest(2, 1001, "PLN"))
                .exchange()
                .expectStatus().isNotFound();

        assertThat(orderCountForCart(1001)).isEqualTo(0);
    }

    @Test
    void shouldRejectEmptyOrClosedCart() {
        webTestClient.post()
                .uri("/orders/checkout")
                .bodyValue(new CheckoutRequest(1, 1601, "PLN"))
                .exchange()
                .expectStatus().isEqualTo(409);

        webTestClient.post()
                .uri("/orders/checkout")
                .bodyValue(new CheckoutRequest(2, 1602, "PLN"))
                .exchange()
                .expectStatus().isEqualTo(409);

        assertThat(orderCountForCart(1601)).isEqualTo(0);
        assertThat(orderCountForCart(1602)).isEqualTo(0);
    }

    @Test
    void shouldRejectUnavailableInventoryWithoutPersistingOrder() {
        webTestClient.post()
                .uri("/orders/checkout")
                .bodyValue(new CheckoutRequest(3, 1603, "PLN"))
                .exchange()
                .expectStatus().isEqualTo(409);

        assertThat(orderCountForCart(1603)).isEqualTo(0);
        assertThat(cartStatus(1603)).isEqualTo("OPEN");
    }

    @Test
    void shouldReturnBadGatewayWhenUpstreamFails() {
        webTestClient.post()
                .uri("/orders/checkout?pricingFailRate=100")
                .bodyValue(new CheckoutRequest(4, 1004, "PLN"))
                .exchange()
                .expectStatus().isEqualTo(502);

        assertThat(orderCountForCart(1004)).isEqualTo(0);
        assertThat(cartStatus(1004)).isEqualTo("OPEN");
    }

    @Test
    void shouldReturnGatewayTimeoutWhenUpstreamTimesOut() {
        webTestClient.post()
                .uri("/orders/checkout?pricingDelayMs=100&timeoutMs=10")
                .bodyValue(new CheckoutRequest(5, 1005, "PLN"))
                .exchange()
                .expectStatus().isEqualTo(504);

        assertThat(orderCountForCart(1005)).isEqualTo(0);
        assertThat(cartStatus(1005)).isEqualTo("OPEN");
    }

    @Test
    void shouldRejectInvalidRequestAndParameters() {
        webTestClient.post()
                .uri("/orders/checkout")
                .contentType(APPLICATION_JSON)
                .bodyValue("""
                        {"customerId":0,"cartId":1001,"currency":""}
                        """)
                .exchange()
                .expectStatus().isBadRequest();

        webTestClient.post()
                .uri("/orders/checkout?inventoryFailRate=101")
                .bodyValue(new CheckoutRequest(1, 1001, "PLN"))
                .exchange()
                .expectStatus().isBadRequest();
    }

    @Test
    void shouldProduceStableSignatureForSameCheckoutData() {
        CheckoutResponse first = checkout(2, 1002, "PLN");
        cleanupCheckout(1002);
        CheckoutResponse second = checkout(2, 1002, "PLN");

        assertThat(first.orderSignature()).isEqualTo(second.orderSignature());
    }

    @Test
    void shouldUseConfiguredDefaultTimeoutWhenTimeoutMsIsMissing() {
        webTestClient.post()
                .uri("/orders/checkout?pricingDelayMs=1500")
                .bodyValue(new CheckoutRequest(6, 1006, "PLN"))
                .exchange()
                .expectStatus().isCreated();

        assertThat(orderCountForCart(1006)).isEqualTo(1);
    }

    @Test
    void shouldAllowOnlySingleCheckoutForSameCartUnderConcurrency() throws Exception {
        ExecutorService executorService = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        try {
            Future<Integer> first = executorService.submit(() -> runConcurrentCheckout(7, 1007, ready, start));
            Future<Integer> second = executorService.submit(() -> runConcurrentCheckout(7, 1007, ready, start));

            ready.await();
            start.countDown();

            List<Integer> statuses = List.of(first.get(), second.get());
            assertThat(statuses).containsExactlyInAnyOrder(201, 409);
            assertThat(orderCountForCart(1007)).isEqualTo(1);
            assertThat(cartStatus(1007)).isEqualTo("CHECKED_OUT");
        }
        finally {
            executorService.shutdownNow();
        }
    }

    private CheckoutResponse checkout(long customerId, long cartId, String currency) {
        return webTestClient.post()
                .uri("/orders/checkout")
                .bodyValue(new CheckoutRequest(customerId, cartId, currency))
                .exchange()
                .expectStatus().isCreated()
                .expectBody(CheckoutResponse.class)
                .returnResult()
                .getResponseBody();
    }

    private int orderCountForCart(long cartId) {
        return queryInt("SELECT COUNT(*) AS value FROM orders WHERE cart_id = :cartId", cartId);
    }

    private int orderItemCountForCart(long cartId) {
        return queryInt("""
                SELECT COUNT(*) AS value
                FROM order_items
                WHERE order_id IN (SELECT id FROM orders WHERE cart_id = :cartId)
                """, cartId);
    }

    private String cartStatus(long cartId) {
        return databaseClient.sql("SELECT status FROM carts WHERE id = :cartId")
                .bind("cartId", cartId)
                .map((row, metadata) -> row.get("status", String.class))
                .one()
                .block();
    }

    private void cleanupCheckout(long cartId) {
        databaseClient.sql("""
                        DELETE FROM order_items
                        WHERE order_id IN (SELECT id FROM orders WHERE cart_id = :cartId)
                        """)
                .bind("cartId", cartId)
                .fetch()
                .rowsUpdated()
                .then(databaseClient.sql("DELETE FROM orders WHERE cart_id = :cartId")
                        .bind("cartId", cartId)
                        .fetch()
                        .rowsUpdated())
                .then(databaseClient.sql("""
                                UPDATE carts
                                SET status = 'OPEN',
                                    updated_at = NOW()
                                WHERE id = :cartId
                                """)
                        .bind("cartId", cartId)
                        .fetch()
                        .rowsUpdated())
                .block();
    }

    private int queryInt(String sql, long cartId) {
        Integer value = databaseClient.sql(sql)
                .bind("cartId", cartId)
                .map((row, metadata) -> row.get("value", Integer.class))
                .one()
                .block();
        return value == null ? 0 : value;
    }

    private int runConcurrentCheckout(
            long customerId,
            long cartId,
            CountDownLatch ready,
            CountDownLatch start
    ) {
        try {
            ready.countDown();
            start.await();
            return webTestClient.post()
                    .uri("/orders/checkout")
                    .bodyValue(new CheckoutRequest(customerId, cartId, "PLN"))
                    .exchange()
                    .expectBody()
                    .returnResult()
                    .getStatus()
                    .value();
        }
        catch (Exception exception) {
            throw new RuntimeException(exception);
        }
    }

    private static synchronized void ensureUpstreamMockStarted() {
        if (upstreamMockContext != null) {
            return;
        }

        upstreamMockContext = new SpringApplicationBuilder(UpstreamMockApplication.class)
                .properties("server.port=0")
                .run();

        Integer port = upstreamMockContext.getEnvironment().getProperty("local.server.port", Integer.class);
        upstreamBaseUrl = "http://localhost:" + port;
    }
}
