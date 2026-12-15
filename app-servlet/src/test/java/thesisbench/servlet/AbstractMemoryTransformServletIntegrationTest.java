package thesisbench.servlet;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
abstract class AbstractMemoryTransformServletIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void shouldTransformMemoryPayload() throws Exception {
        mockMvc.perform(post("/memory/transform")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(sampleRequestJson()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inputRecords").value(10))
                .andExpect(jsonPath("$.filteredRecords").value(8))
                .andExpect(jsonPath("$.droppedRecords").value(2))
                .andExpect(jsonPath("$.distinctGroups").value(4))
                .andExpect(jsonPath("$.totalAmount").value(1420.5))
                .andExpect(jsonPath("$.totalQuantity").value(40))
                .andExpect(jsonPath("$.topGroups", hasSize(2)))
                .andExpect(jsonPath("$.topGroups[0].category").value("TOYS"))
                .andExpect(jsonPath("$.topGroups[0].region").value("EU"))
                .andExpect(jsonPath("$.topGroups[0].recordCount").value(2))
                .andExpect(jsonPath("$.topGroups[0].totalAmount").value(440.0))
                .andExpect(jsonPath("$.topGroups[0].totalQuantity").value(21))
                .andExpect(jsonPath("$.topGroups[0].latestEventTime").value("2026-03-07T10:15:30Z"))
                .andExpect(jsonPath("$.topGroups[1].category").value("BOOKS"))
                .andExpect(jsonPath("$.topGroups[1].region").value("US"))
                .andExpect(jsonPath("$.threadModel").value(expectedThreadModel()));
    }

    @Test
    void shouldRejectInvalidRequest() throws Exception {
        mockMvc.perform(post("/memory/transform")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "topN": 0,
                                  "records": []
                                }
                                """))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/memory/transform")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "topN": 10,
                                  "records": []
                                }
                                """))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/memory/transform")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "topN": 10,
                                  "records": [
                                    {
                                      "id": 1,
                                      "region": "EU",
                                      "amount": 120.50,
                                      "quantity": 2,
                                      "active": true,
                                      "eventTime": "2026-03-01T10:15:30Z",
                                      "tags": ["promo"],
                                      "attributes": {"channel": "mobile"}
                                    }
                                  ]
                                }
                                """))
                .andExpect(status().isBadRequest());
    }

    @Test
    void shouldProduceDeterministicResponse() throws Exception {
        String first = execute(sampleRequestJson());
        String second = execute(sampleRequestJson());

        assertThat(first).isEqualTo(second);
    }

    @Test
    void shouldHandleMediumPayload() throws Exception {
        mockMvc.perform(post("/memory/transform")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(generateRequestJson(3000, 10)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inputRecords").value(3000))
                .andExpect(jsonPath("$.filteredRecords").value(greaterThan(0)))
                .andExpect(jsonPath("$.topGroups", hasSize(10)))
                .andExpect(jsonPath("$.threadModel").value(expectedThreadModel()));
    }

    protected abstract String expectedThreadModel();

    private String execute(String requestBody) throws Exception {
        return mockMvc.perform(post("/memory/transform")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
    }

    private String sampleRequestJson() {
        return """
                {
                  "topN": 2,
                  "records": [
                    {"id":1,"category":"BOOKS","region":"EU","amount":120.50,"quantity":2,"active":true,"eventTime":"2026-03-01T10:15:30Z","tags":["promo","online"],"attributes":{"channel":"mobile","priority":"high"}},
                    {"id":2,"category":"BOOKS","region":"EU","amount":50.00,"quantity":1,"active":true,"eventTime":"2026-03-02T10:15:30Z","tags":["promo"],"attributes":{"channel":"web","priority":"medium"}},
                    {"id":3,"category":"GAMES","region":"US","amount":300.00,"quantity":5,"active":true,"eventTime":"2026-03-03T10:15:30Z","tags":["store"],"attributes":{"channel":"store","priority":"low"}},
                    {"id":4,"category":"GAMES","region":"US","amount":-1.00,"quantity":2,"active":true,"eventTime":"2026-03-04T10:15:30Z","tags":["store"],"attributes":{"channel":"store","priority":"low"}},
                    {"id":5,"category":"BOOKS","region":"US","amount":200.00,"quantity":4,"active":false,"eventTime":"2026-03-05T10:15:30Z","tags":["online"],"attributes":{"channel":"web","priority":"high"}},
                    {"id":6,"category":"BOOKS","region":"EU","amount":70.00,"quantity":3,"active":true,"eventTime":"2026-03-04T10:15:30Z","tags":["promo"],"attributes":{"channel":"mobile","priority":"high"}},
                    {"id":7,"category":"BOOKS","region":"US","amount":300.00,"quantity":6,"active":true,"eventTime":"2026-03-05T10:15:30Z","tags":["online"],"attributes":{"channel":"web","priority":"high"}},
                    {"id":8,"category":"BOOKS","region":"US","amount":140.00,"quantity":2,"active":true,"eventTime":"2026-03-06T10:15:30Z","tags":["online"],"attributes":{"channel":"web","priority":"medium"}},
                    {"id":9,"category":"TOYS","region":"EU","amount":300.00,"quantity":1,"active":true,"eventTime":"2026-03-07T10:15:30Z","tags":["promo"],"attributes":{"channel":"mobile","priority":"high"}},
                    {"id":10,"category":"TOYS","region":"EU","amount":140.00,"quantity":20,"active":true,"eventTime":"2026-03-06T10:15:30Z","tags":["promo"],"attributes":{"channel":"mobile","priority":"medium"}}
                  ]
                }
                """;
    }

    private String generateRequestJson(int recordsCount, int topN) {
        StringBuilder builder = new StringBuilder(recordsCount * 220);
        builder.append("{\"topN\":").append(topN).append(",\"records\":[");
        for (int index = 0; index < recordsCount; index++) {
            if (index > 0) {
                builder.append(',');
            }
            builder.append(recordJson(index + 1));
        }
        builder.append("]}");
        return builder.toString();
    }

    private String recordJson(int id) {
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
        String amount = id % 10 == 0 ? "0.00" : String.format(java.util.Locale.US, "%d.%02d", 10 + (id % 90), id % 100);
        int quantity = id % 11;
        String eventTime = String.format("2026-03-%02dT10:%02d:30Z", (id % 28) + 1, id % 60);

        return new StringBuilder(240)
                .append("{\"id\":").append(id)
                .append(",\"category\":\"").append(category).append('"')
                .append(",\"region\":\"").append(region).append('"')
                .append(",\"amount\":").append(amount)
                .append(",\"quantity\":").append(quantity)
                .append(",\"active\":").append(active)
                .append(",\"eventTime\":\"").append(eventTime).append('"')
                .append(",\"tags\":[\"promo\",\"online\",\"bulk\"]")
                .append(",\"attributes\":{\"channel\":\"mobile\",\"priority\":\"high\",\"segment\":\"s").append(id % 10).append("\"}}")
                .toString();
    }
}
