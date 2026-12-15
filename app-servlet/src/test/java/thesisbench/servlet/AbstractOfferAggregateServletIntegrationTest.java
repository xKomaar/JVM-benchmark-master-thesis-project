package thesisbench.servlet;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import thesisbench.upstreammock.UpstreamMockApplication;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
abstract class AbstractOfferAggregateServletIntegrationTest {

    private static ConfigurableApplicationContext upstreamMockContext;
    private static String upstreamBaseUrl;

    @Autowired
    private MockMvc mockMvc;

    @DynamicPropertySource
    static void overrideProperties(DynamicPropertyRegistry registry) {
        ensureUpstreamMockStarted();
        registry.add("app.upstream.base-url", () -> upstreamBaseUrl);
    }

    @AfterAll
    static void stopUpstreamMock() {
        if (upstreamMockContext != null) {
            upstreamMockContext.close();
            upstreamMockContext = null;
            upstreamBaseUrl = null;
        }
    }

    @Test
    void shouldReturnAggregatedOffer() throws Exception {
        mockMvc.perform(get("/offers/aggregate").queryParam("productId", "A"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.productId").value("A"))
                .andExpect(jsonPath("$.pricing.currency").value("PLN"))
                .andExpect(jsonPath("$.pricing.basePrice").value(165.65))
                .andExpect(jsonPath("$.pricing.discountPrice").value(140.65))
                .andExpect(jsonPath("$.inventory.available").value(false))
                .andExpect(jsonPath("$.inventory.quantity").value(75))
                .andExpect(jsonPath("$.shipping.method").value("PICKUP"))
                .andExpect(jsonPath("$.shipping.estimatedDays").value(1))
                .andExpect(jsonPath("$.shipping.cost").value(14.65))
                .andExpect(jsonPath("$.recommendations.items", hasSize(3)))
                .andExpect(jsonPath("$.recommendations.items[0]").value("P215"))
                .andExpect(jsonPath("$.recommendations.items[1]").value("P216"))
                .andExpect(jsonPath("$.recommendations.items[2]").value("P217"))
                .andExpect(jsonPath("$.partialFailure").value(false))
                .andExpect(jsonPath("$.failedServices", hasSize(0)));
    }

    @Test
    void shouldReturnPartialFailureOnTimeout() throws Exception {
        mockMvc.perform(get("/offers/aggregate")
                        .queryParam("productId", "A")
                        .queryParam("delayMs", "100")
                        .queryParam("timeoutMs", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.partialFailure").value(true))
                .andExpect(jsonPath("$.failedServices", containsInAnyOrder(
                        "pricing",
                        "inventory",
                        "shipping",
                        "recommendations"
                )))
                .andExpect(jsonPath("$.pricing").doesNotExist())
                .andExpect(jsonPath("$.inventory").doesNotExist())
                .andExpect(jsonPath("$.shipping").doesNotExist())
                .andExpect(jsonPath("$.recommendations").doesNotExist());
    }

    @Test
    void shouldRejectInvalidParameters() throws Exception {
        mockMvc.perform(get("/offers/aggregate"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/offers/aggregate")
                        .queryParam("productId", "A")
                        .queryParam("failRate", "101"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/offers/aggregate")
                        .queryParam("productId", "A")
                        .queryParam("delayMs", "-1"))
                .andExpect(status().isBadRequest());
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
