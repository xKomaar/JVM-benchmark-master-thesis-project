package thesisbench.reactive;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient;
import org.springframework.http.MediaType;
import org.springframework.test.web.reactive.server.WebTestClient;
import thesisbench.contracts.HashComputeRequest;
import thesisbench.contracts.HashComputeResponse;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureWebTestClient
class HashComputeReactiveIntegrationTest {

    @Autowired
    private WebTestClient webTestClient;

    @Test
    void shouldComputeHash() {
        webTestClient.post()
                .uri("/compute/hash")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(validRequest())
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.algorithm").isEqualTo("SHA-256")
                .jsonPath("$.payloadSizeKb").isEqualTo(8)
                .jsonPath("$.iterations").isEqualTo(250)
                .jsonPath("$.digestHex").isNotEmpty()
                .jsonPath("$.durationMicros").value(org.hamcrest.Matchers.greaterThan(0))
                .jsonPath("$.threadModel").isEqualTo("reactive");
    }

    @Test
    void shouldRejectInvalidRequest() {
        webTestClient.post()
                .uri("/compute/hash")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of(
                        "payloadSizeKb", 8,
                        "iterations", 250
                ))
                .exchange()
                .expectStatus().isBadRequest();

        webTestClient.post()
                .uri("/compute/hash")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(new HashComputeRequest("SHA-1", 8, 250))
                .exchange()
                .expectStatus().isBadRequest();

        webTestClient.post()
                .uri("/compute/hash")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(new HashComputeRequest("SHA-256", 0, 250))
                .exchange()
                .expectStatus().isBadRequest();

        webTestClient.post()
                .uri("/compute/hash")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(new HashComputeRequest("SHA-256", 8, 0))
                .exchange()
                .expectStatus().isBadRequest();
    }

    @Test
    void shouldProduceDeterministicDigestForSameRequest() {
        HashComputeResponse first = executeValidRequest();
        HashComputeResponse second = executeValidRequest();

        assertThat(first).isNotNull();
        assertThat(second).isNotNull();
        assertThat(first.digestHex()).isEqualTo(second.digestHex());
        assertThat(first.threadModel()).isEqualTo("reactive");
        assertThat(second.threadModel()).isEqualTo("reactive");
    }

    private HashComputeResponse executeValidRequest() {
        return webTestClient.post()
                .uri("/compute/hash")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(validRequest())
                .exchange()
                .expectStatus().isOk()
                .expectBody(HashComputeResponse.class)
                .returnResult()
                .getResponseBody();
    }

    private HashComputeRequest validRequest() {
        return new HashComputeRequest("SHA-256", 8, 250);
    }
}
