package thesisbench.reactive;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import thesisbench.migrations.DbMigrationRunner;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureWebTestClient
@ActiveProfiles("dev")
@Testcontainers
class AccountSummaryReactiveIntegrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRESQL = new PostgreSQLContainer<>("postgres:17")
            .withDatabaseName("thesisbench")
            .withUsername("thesis")
            .withPassword("thesis");

    @Autowired
    private WebTestClient webTestClient;

    @DynamicPropertySource
    static void overrideProperties(DynamicPropertyRegistry registry) {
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
    }

    @BeforeAll
    static void migrateDatabase() {
        DbMigrationRunner.migrate(
                POSTGRESQL.getJdbcUrl(),
                POSTGRESQL.getUsername(),
                POSTGRESQL.getPassword()
        );
    }

    @Test
    void shouldReturnAccountSummary() {
        webTestClient.get()
                .uri("/accounts/1/summary")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.accountId").isEqualTo(1)
                .jsonPath("$.ownerName").isEqualTo("Owner 1")
                .jsonPath("$.currency").isEqualTo("PLN")
                .jsonPath("$.status").isEqualTo("ACTIVE")
                .jsonPath("$.availableBalance").isEqualTo(1100)
                .jsonPath("$.dailyLimit").isEqualTo(2000)
                .jsonPath("$.monthlyLimit").isEqualTo(15000)
                .jsonPath("$.totalIncomingLast20").isEqualTo(9100)
                .jsonPath("$.totalOutgoingLast20").isEqualTo(9000)
                .jsonPath("$.dbDelayMs").isEqualTo(0)
                .jsonPath("$.recentTransactions.length()").isEqualTo(20)
                .jsonPath("$.recentTransactions[0].id").isEqualTo(1100)
                .jsonPath("$.recentTransactions[0].direction").isEqualTo("INCOMING")
                .jsonPath("$.recentTransactions[0].amount").isEqualTo(1000)
                .jsonPath("$.recentTransactions[0].title").isEqualTo("Transaction 100")
                .jsonPath("$.recentTransactions[0].bookingTime").isEqualTo("2026-03-01T01:40:00Z");
    }

    @Test
    void shouldReturnNotFoundForMissingAccount() {
        webTestClient.get()
                .uri("/accounts/1001/summary")
                .exchange()
                .expectStatus().isNotFound();
    }

    @Test
    void shouldApplyDatabaseDelay() {
        webTestClient.get()
                .uri("/accounts/1/summary?delayMs=50")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.dbDelayMs").isEqualTo(50);
    }

    @Test
    void shouldRejectInvalidDelay() {
        webTestClient.get()
                .uri("/accounts/1/summary?delayMs=-1")
                .exchange()
                .expectStatus().isBadRequest();

        webTestClient.get()
                .uri("/accounts/1/summary?delayMs=5001")
                .exchange()
                .expectStatus().isBadRequest();
    }
}
