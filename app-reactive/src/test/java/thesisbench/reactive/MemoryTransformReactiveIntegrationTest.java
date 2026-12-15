package thesisbench.reactive;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient;
import org.springframework.http.MediaType;
import org.springframework.test.web.reactive.server.WebTestClient;
import thesisbench.contracts.MemoryTransformRecord;
import thesisbench.contracts.MemoryTransformRequest;
import thesisbench.contracts.MemoryTransformResponse;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureWebTestClient
class MemoryTransformReactiveIntegrationTest {

    @Autowired
    private WebTestClient webTestClient;

    @Test
    void shouldTransformMemoryPayload() {
        MemoryTransformResponse response = execute(sampleRequest());

        assertThat(response).isNotNull();
        assertThat(response.inputRecords()).isEqualTo(10);
        assertThat(response.filteredRecords()).isEqualTo(8);
        assertThat(response.droppedRecords()).isEqualTo(2);
        assertThat(response.distinctGroups()).isEqualTo(4);
        assertThat(response.totalAmount()).isEqualByComparingTo("1420.50");
        assertThat(response.totalQuantity()).isEqualTo(40);
        assertThat(response.topGroups()).hasSize(2);
        assertThat(response.topGroups().get(0).category()).isEqualTo("TOYS");
        assertThat(response.topGroups().get(0).region()).isEqualTo("EU");
        assertThat(response.threadModel()).isEqualTo("reactive");
    }

    @Test
    void shouldRejectInvalidRequest() {
        webTestClient.post()
                .uri("/memory/transform")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of(
                        "topN", 0,
                        "records", List.of()
                ))
                .exchange()
                .expectStatus().isBadRequest();

        webTestClient.post()
                .uri("/memory/transform")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of(
                        "topN", 10,
                        "records", List.of()
                ))
                .exchange()
                .expectStatus().isBadRequest();

        webTestClient.post()
                .uri("/memory/transform")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of(
                        "topN", 10,
                        "records", List.of(Map.of(
                                "id", 1,
                                "region", "EU",
                                "amount", 120.50,
                                "quantity", 2,
                                "active", true,
                                "eventTime", "2026-03-01T10:15:30Z",
                                "tags", List.of("promo"),
                                "attributes", Map.of("channel", "mobile")
                        ))
                ))
                .exchange()
                .expectStatus().isBadRequest();
    }

    @Test
    void shouldProduceDeterministicResponse() {
        MemoryTransformResponse first = execute(sampleRequest());
        MemoryTransformResponse second = execute(sampleRequest());

        assertThat(first).isEqualTo(second);
    }

    @Test
    void shouldHandleMediumPayload() {
        MemoryTransformResponse response = execute(generatedRequest(3000, 10));

        assertThat(response).isNotNull();
        assertThat(response.inputRecords()).isEqualTo(3000);
        assertThat(response.filteredRecords()).isGreaterThan(0);
        assertThat(response.topGroups()).hasSize(10);
        assertThat(response.threadModel()).isEqualTo("reactive");
    }

    private MemoryTransformResponse execute(MemoryTransformRequest request) {
        return webTestClient.post()
                .uri("/memory/transform")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(request)
                .exchange()
                .expectStatus().isOk()
                .expectBody(MemoryTransformResponse.class)
                .returnResult()
                .getResponseBody();
    }

    private MemoryTransformRequest sampleRequest() {
        return new MemoryTransformRequest(2, List.of(
                record(1L, "BOOKS", "EU", "120.50", 2, true, "2026-03-01T10:15:30Z"),
                record(2L, "BOOKS", "EU", "50.00", 1, true, "2026-03-02T10:15:30Z"),
                record(3L, "GAMES", "US", "300.00", 5, true, "2026-03-03T10:15:30Z"),
                record(4L, "GAMES", "US", "-1.00", 2, true, "2026-03-04T10:15:30Z"),
                record(5L, "BOOKS", "US", "200.00", 4, false, "2026-03-05T10:15:30Z"),
                record(6L, "BOOKS", "EU", "70.00", 3, true, "2026-03-04T10:15:30Z"),
                record(7L, "BOOKS", "US", "300.00", 6, true, "2026-03-05T10:15:30Z"),
                record(8L, "BOOKS", "US", "140.00", 2, true, "2026-03-06T10:15:30Z"),
                record(9L, "TOYS", "EU", "300.00", 1, true, "2026-03-07T10:15:30Z"),
                record(10L, "TOYS", "EU", "140.00", 20, true, "2026-03-06T10:15:30Z")
        ));
    }

    private MemoryTransformRequest generatedRequest(int recordsCount, int topN) {
        List<MemoryTransformRecord> records = new ArrayList<>(recordsCount);
        for (int id = 1; id <= recordsCount; id++) {
            String category = switch (id % 4) {
                case 0 -> "BOOKS";
                case 1 -> "GAMES";
                case 2 -> "TOYS";
                default -> "ELECTRONICS";
            };
            String region = switch (id % 3) {
                case 0 -> "EU";
                case 1 -> "US";
                default -> "APAC";
            };
            boolean active = id % 7 != 0;
            BigDecimal amount = id % 10 == 0
                    ? BigDecimal.ZERO
                    : new BigDecimal(String.format(java.util.Locale.US, "%d.%02d", 10 + (id % 90), id % 100));
            int quantity = id % 11;
            String eventTime = String.format("2026-03-%02dT10:%02d:30Z", (id % 28) + 1, id % 60);

            records.add(new MemoryTransformRecord(
                    (long) id,
                    category,
                    region,
                    amount,
                    quantity,
                    active,
                    Instant.parse(eventTime),
                    List.of("promo", "online", "bulk"),
                    Map.of("channel", "mobile", "priority", "high", "segment", "s" + (id % 10))
            ));
        }
        return new MemoryTransformRequest(topN, records);
    }

    private MemoryTransformRecord record(
            long id,
            String category,
            String region,
            String amount,
            int quantity,
            boolean active,
            String eventTime
    ) {
        return new MemoryTransformRecord(
                id,
                category,
                region,
                new BigDecimal(amount),
                quantity,
                active,
                Instant.parse(eventTime),
                List.of("promo", "online"),
                Map.of("channel", "mobile", "priority", "high")
        );
    }
}
