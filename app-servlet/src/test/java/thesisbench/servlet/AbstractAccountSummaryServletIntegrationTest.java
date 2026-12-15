package thesisbench.servlet;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import thesisbench.migrations.DbMigrationRunner;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
abstract class AbstractAccountSummaryServletIntegrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRESQL = new PostgreSQLContainer<>("postgres:17")
            .withDatabaseName("thesisbench")
            .withUsername("thesis")
            .withPassword("thesis");

    @Autowired
    private MockMvc mockMvc;

    @DynamicPropertySource
    static void overrideProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRESQL::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRESQL::getUsername);
        registry.add("spring.datasource.password", POSTGRESQL::getPassword);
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
    void shouldReturnAccountSummary() throws Exception {
        mockMvc.perform(get("/accounts/1/summary"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accountId").value(1))
                .andExpect(jsonPath("$.ownerName").value("Owner 1"))
                .andExpect(jsonPath("$.currency").value("PLN"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.availableBalance").value(1100))
                .andExpect(jsonPath("$.dailyLimit").value(2000))
                .andExpect(jsonPath("$.monthlyLimit").value(15000))
                .andExpect(jsonPath("$.totalIncomingLast20").value(9100))
                .andExpect(jsonPath("$.totalOutgoingLast20").value(9000))
                .andExpect(jsonPath("$.dbDelayMs").value(0))
                .andExpect(jsonPath("$.recentTransactions", hasSize(20)))
                .andExpect(jsonPath("$.recentTransactions[0].id").value(1100))
                .andExpect(jsonPath("$.recentTransactions[0].direction").value("INCOMING"))
                .andExpect(jsonPath("$.recentTransactions[0].amount").value(1000))
                .andExpect(jsonPath("$.recentTransactions[0].title").value("Transaction 100"))
                .andExpect(jsonPath("$.recentTransactions[0].bookingTime").value("2026-03-01T01:40:00Z"));
    }

    @Test
    void shouldReturnNotFoundForMissingAccount() throws Exception {
        mockMvc.perform(get("/accounts/1001/summary"))
                .andExpect(status().isNotFound());
    }

    @Test
    void shouldApplyDatabaseDelay() throws Exception {
        mockMvc.perform(get("/accounts/1/summary").queryParam("delayMs", "50"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dbDelayMs").value(50));
    }

    @Test
    void shouldRejectInvalidDelay() throws Exception {
        mockMvc.perform(get("/accounts/1/summary").queryParam("delayMs", "-1"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/accounts/1/summary").queryParam("delayMs", "5001"))
                .andExpect(status().isBadRequest());
    }
}
