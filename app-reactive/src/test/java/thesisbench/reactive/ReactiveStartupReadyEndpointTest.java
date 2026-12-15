package thesisbench.reactive;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.reactive.server.WebTestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureWebTestClient
@ActiveProfiles("startup")
class ReactiveStartupReadyEndpointTest {

    @Autowired
    private WebTestClient webTestClient;

    @Test
    void shouldReturnReactiveReadyResponseForStartupSlice() {
        webTestClient.get()
                .uri("/health/ready")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.status").isEqualTo("UP")
                .jsonPath("$.app").isEqualTo("app-reactive")
                .jsonPath("$.mode").isEqualTo("reactive");
    }

    @Test
    void shouldExposeOnlyMinimalStartupSlice() {
        webTestClient.get()
                .uri("/actuator/health")
                .exchange()
                .expectStatus().isOk();

        webTestClient.post()
                .uri("/compute/hash")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("""
                        {"algorithm":"SHA-256","payloadSizeKb":8,"iterations":10}
                        """)
                .exchange()
                .expectStatus().isNotFound();

        webTestClient.post()
                .uri("/memory/transform")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("""
                        {"topN":1,"records":[]}
                        """)
                .exchange()
                .expectStatus().isNotFound();
    }
}
