package thesisbench.upstreammock;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient;
import org.springframework.http.MediaType;
import org.springframework.test.web.reactive.server.WebTestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureWebTestClient
class UpstreamMockWebFluxTest {

    @Autowired
    private WebTestClient webTestClient;

    @Test
    void pricingEndpointReturnsResponse() {
        webTestClient.get()
                .uri("/mock/pricing?productId=P123&delayMs=0&failRate=0")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.currency").isEqualTo("PLN")
                .jsonPath("$.basePrice").exists()
                .jsonPath("$.discountPrice").exists();
    }

    @Test
    void bulkPricingEndpointReturnsItems() {
        webTestClient.post()
                .uri("/mock/pricing/bulk")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("""
                        {
                          "currency": "PLN",
                          "items": [
                            { "productId": "P100", "quantity": 2 },
                            { "productId": "P101", "quantity": 1 }
                          ],
                          "delayMs": 0,
                          "failRate": 0
                        }
                        """)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.currency").isEqualTo("PLN")
                .jsonPath("$.items.length()").isEqualTo(2)
                .jsonPath("$.items[0].productId").isEqualTo("P100");
    }
}
