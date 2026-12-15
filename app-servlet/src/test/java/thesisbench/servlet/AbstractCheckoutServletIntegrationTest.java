package thesisbench.servlet;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import thesisbench.migrations.DbMigrationRunner;
import thesisbench.upstreammock.UpstreamMockApplication;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
abstract class AbstractCheckoutServletIntegrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRESQL = new PostgreSQLContainer<>("postgres:17")
            .withDatabaseName("thesisbench")
            .withUsername("thesis")
            .withPassword("thesis");

    private static ConfigurableApplicationContext upstreamMockContext;
    private static String upstreamBaseUrl;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private DataSource dataSource;

    @DynamicPropertySource
    static void overrideProperties(DynamicPropertyRegistry registry) {
        ensureUpstreamMockStarted();
        registry.add("spring.datasource.url", POSTGRESQL::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRESQL::getUsername);
        registry.add("spring.datasource.password", POSTGRESQL::getPassword);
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
        jdbcClient().sql("DELETE FROM order_items").update();
        jdbcClient().sql("DELETE FROM orders").update();
        jdbcClient().sql("""
                        UPDATE carts
                        SET status = 'OPEN',
                            updated_at = NOW()
                        WHERE (id BETWEEN 1001 AND 1500)
                           OR id IN (1601, 1603)
                        """)
                .update();
        jdbcClient().sql("""
                        UPDATE carts
                        SET status = 'CLOSED',
                            updated_at = NOW()
                        WHERE id = 1602
                        """)
                .update();
    }

    @Test
    void shouldCheckoutAndPersistOrder() throws Exception {
        String responseJson = mockMvc.perform(post("/orders/checkout")
                        .contentType(APPLICATION_JSON)
                        .content(requestJson(1, 1001, "PLN")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.customerId").value(1))
                .andExpect(jsonPath("$.cartId").value(1001))
                .andExpect(jsonPath("$.currency").value("PLN"))
                .andExpect(jsonPath("$.status").value("CREATED"))
                .andExpect(jsonPath("$.shippingMethod").value("COURIER"))
                .andExpect(jsonPath("$.estimatedDays").value(2))
                .andExpect(jsonPath("$.itemCount").value(7))
                .andExpect(jsonPath("$.lines.length()").value(4))
                .andExpect(jsonPath("$.threadModel").value(expectedThreadModel()))
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThat(JsonPath.read(responseJson, "$.orderSignature").toString()).isNotBlank();
        assertThat(orderCountForCart(1001)).isEqualTo(1);
        assertThat(orderItemCountForCart(1001)).isEqualTo(4);
        assertThat(cartStatus(1001)).isEqualTo("CHECKED_OUT");
    }

    @Test
    void shouldReturnNotFoundForMissingCustomerOrCart() throws Exception {
        mockMvc.perform(post("/orders/checkout")
                        .contentType(APPLICATION_JSON)
                        .content(requestJson(999, 1001, "PLN")))
                .andExpect(status().isNotFound());

        mockMvc.perform(post("/orders/checkout")
                        .contentType(APPLICATION_JSON)
                        .content(requestJson(2, 1001, "PLN")))
                .andExpect(status().isNotFound());

        assertThat(orderCountForCart(1001)).isEqualTo(0);
    }

    @Test
    void shouldRejectEmptyOrClosedCart() throws Exception {
        mockMvc.perform(post("/orders/checkout")
                        .contentType(APPLICATION_JSON)
                        .content(requestJson(1, 1601, "PLN")))
                .andExpect(status().isConflict());

        mockMvc.perform(post("/orders/checkout")
                        .contentType(APPLICATION_JSON)
                        .content(requestJson(2, 1602, "PLN")))
                .andExpect(status().isConflict());

        assertThat(orderCountForCart(1601)).isEqualTo(0);
        assertThat(orderCountForCart(1602)).isEqualTo(0);
    }

    @Test
    void shouldRejectUnavailableInventoryWithoutPersistingOrder() throws Exception {
        mockMvc.perform(post("/orders/checkout")
                        .contentType(APPLICATION_JSON)
                        .content(requestJson(3, 1603, "PLN")))
                .andExpect(status().isConflict());

        assertThat(orderCountForCart(1603)).isEqualTo(0);
        assertThat(cartStatus(1603)).isEqualTo("OPEN");
    }

    @Test
    void shouldReturnBadGatewayWhenUpstreamFails() throws Exception {
        mockMvc.perform(post("/orders/checkout")
                        .queryParam("pricingFailRate", "100")
                        .contentType(APPLICATION_JSON)
                        .content(requestJson(4, 1004, "PLN")))
                .andExpect(status().isBadGateway());

        assertThat(orderCountForCart(1004)).isEqualTo(0);
        assertThat(cartStatus(1004)).isEqualTo("OPEN");
    }

    @Test
    void shouldReturnGatewayTimeoutWhenUpstreamTimesOut() throws Exception {
        mockMvc.perform(post("/orders/checkout")
                        .queryParam("pricingDelayMs", "100")
                        .queryParam("timeoutMs", "10")
                        .contentType(APPLICATION_JSON)
                        .content(requestJson(5, 1005, "PLN")))
                .andExpect(status().isGatewayTimeout());

        assertThat(orderCountForCart(1005)).isEqualTo(0);
        assertThat(cartStatus(1005)).isEqualTo("OPEN");
    }

    @Test
    void shouldRejectInvalidRequestAndParameters() throws Exception {
        mockMvc.perform(post("/orders/checkout")
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {"customerId":0,"cartId":1001,"currency":""}
                                """))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/orders/checkout")
                        .queryParam("inventoryFailRate", "101")
                        .contentType(APPLICATION_JSON)
                        .content(requestJson(1, 1001, "PLN")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void shouldProduceStableSignatureForSameCheckoutData() throws Exception {
        String first = checkoutSignature(2, 1002, "PLN");
        cleanupCheckout(1002);
        String second = checkoutSignature(2, 1002, "PLN");

        assertThat(first).isEqualTo(second);
    }

    @Test
    void shouldUseConfiguredDefaultTimeoutWhenTimeoutMsIsMissing() throws Exception {
        mockMvc.perform(post("/orders/checkout")
                        .queryParam("pricingDelayMs", "1500")
                        .contentType(APPLICATION_JSON)
                        .content(requestJson(6, 1006, "PLN")))
                .andExpect(status().isCreated());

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

    protected abstract String expectedThreadModel();

    private String checkoutSignature(long customerId, long cartId, String currency) throws Exception {
        String responseJson = mockMvc.perform(post("/orders/checkout")
                        .contentType(APPLICATION_JSON)
                        .content(requestJson(customerId, cartId, currency)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();

        return JsonPath.read(responseJson, "$.orderSignature").toString();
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
            return mockMvc.perform(post("/orders/checkout")
                            .contentType(APPLICATION_JSON)
                            .content(requestJson(customerId, cartId, "PLN")))
                    .andReturn()
                    .getResponse()
                    .getStatus();
        }
        catch (Exception exception) {
            throw new RuntimeException(exception);
        }
    }

    private String requestJson(long customerId, long cartId, String currency) {
        return """
                {"customerId":%d,"cartId":%d,"currency":"%s"}
                """.formatted(customerId, cartId, currency);
    }

    private int orderCountForCart(long cartId) {
        return jdbcClient().sql("SELECT COUNT(*) FROM orders WHERE cart_id = :cartId")
                .param("cartId", cartId)
                .query((resultSet, rowNum) -> resultSet.getInt(1))
                .single();
    }

    private int orderItemCountForCart(long cartId) {
        return jdbcClient().sql("""
                        SELECT COUNT(*)
                        FROM order_items
                        WHERE order_id IN (SELECT id FROM orders WHERE cart_id = :cartId)
                        """)
                .param("cartId", cartId)
                .query((resultSet, rowNum) -> resultSet.getInt(1))
                .single();
    }

    private String cartStatus(long cartId) {
        return jdbcClient().sql("SELECT status FROM carts WHERE id = :cartId")
                .param("cartId", cartId)
                .query((resultSet, rowNum) -> resultSet.getString(1))
                .single();
    }

    private void cleanupCheckout(long cartId) {
        jdbcClient().sql("""
                        DELETE FROM order_items
                        WHERE order_id IN (SELECT id FROM orders WHERE cart_id = :cartId)
                        """)
                .param("cartId", cartId)
                .update();
        jdbcClient().sql("DELETE FROM orders WHERE cart_id = :cartId")
                .param("cartId", cartId)
                .update();
        jdbcClient().sql("""
                        UPDATE carts
                        SET status = 'OPEN',
                            updated_at = NOW()
                        WHERE id = :cartId
                        """)
                .param("cartId", cartId)
                .update();
    }

    private JdbcClient jdbcClient() {
        return JdbcClient.create(dataSource);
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
