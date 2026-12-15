package thesisbench.reactive;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient;
import org.springframework.test.web.reactive.server.WebTestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureWebTestClient
class ReactiveReadyEndpointTest {

    @Autowired
    private WebTestClient webTestClient;

    @Test
    void shouldReturnReactiveReadyResponse() {
        webTestClient.get()
                .uri("/health/ready")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.status").isEqualTo("UP")
                .jsonPath("$.app").isEqualTo("app-reactive")
                .jsonPath("$.mode").isEqualTo("reactive");
    }
}
