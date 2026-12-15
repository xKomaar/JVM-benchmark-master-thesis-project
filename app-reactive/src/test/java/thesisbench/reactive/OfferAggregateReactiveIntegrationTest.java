package thesisbench.reactive;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;
import thesisbench.upstreammock.UpstreamMockApplication;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureWebTestClient
@ActiveProfiles("dev")
class OfferAggregateReactiveIntegrationTest {

    private static ConfigurableApplicationContext upstreamMockContext;
    private static String upstreamBaseUrl;

    @Autowired
    private WebTestClient webTestClient;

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
    void shouldReturnAggregatedOffer() {
        webTestClient.get()
                .uri("/offers/aggregate?productId=A")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.productId").isEqualTo("A")
                .jsonPath("$.pricing.currency").isEqualTo("PLN")
                .jsonPath("$.pricing.basePrice").isEqualTo(165.65)
                .jsonPath("$.pricing.discountPrice").isEqualTo(140.65)
                .jsonPath("$.inventory.available").isEqualTo(false)
                .jsonPath("$.inventory.quantity").isEqualTo(75)
                .jsonPath("$.shipping.method").isEqualTo("PICKUP")
                .jsonPath("$.shipping.estimatedDays").isEqualTo(1)
                .jsonPath("$.shipping.cost").isEqualTo(14.65)
                .jsonPath("$.recommendations.items.length()").isEqualTo(3)
                .jsonPath("$.recommendations.items[0]").isEqualTo("P215")
                .jsonPath("$.recommendations.items[1]").isEqualTo("P216")
                .jsonPath("$.recommendations.items[2]").isEqualTo("P217")
                .jsonPath("$.partialFailure").isEqualTo(false)
                .jsonPath("$.failedServices.length()").isEqualTo(0);
    }

    @Test
    void shouldReturnPartialFailureOnTimeout() {
        webTestClient.get()
                .uri("/offers/aggregate?productId=A&delayMs=100&timeoutMs=10")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.partialFailure").isEqualTo(true)
                .jsonPath("$.failedServices.length()").isEqualTo(4)
                .jsonPath("$.failedServices[0]").isEqualTo("pricing")
                .jsonPath("$.pricing").doesNotExist()
                .jsonPath("$.inventory").doesNotExist()
                .jsonPath("$.shipping").doesNotExist()
                .jsonPath("$.recommendations").doesNotExist();
    }

    @Test
    void shouldRejectInvalidParameters() {
        webTestClient.get()
                .uri("/offers/aggregate")
                .exchange()
                .expectStatus().isBadRequest();

        webTestClient.get()
                .uri("/offers/aggregate?productId=A&failRate=101")
                .exchange()
                .expectStatus().isBadRequest();

        webTestClient.get()
                .uri("/offers/aggregate?productId=A&delayMs=-1")
                .exchange()
                .expectStatus().isBadRequest();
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
