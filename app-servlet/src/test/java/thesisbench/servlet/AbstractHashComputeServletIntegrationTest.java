package thesisbench.servlet;

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
abstract class AbstractHashComputeServletIntegrationTest {

    private static final Pattern DIGEST_PATTERN = Pattern.compile("\"digestHex\":\"([^\"]+)\"");

    private static final String VALID_REQUEST = """
            {
              "algorithm": "SHA-256",
              "payloadSizeKb": 8,
              "iterations": 250
            }
            """;

    @Autowired
    private MockMvc mockMvc;

    @Test
    void shouldComputeHash() throws Exception {
        mockMvc.perform(post("/compute/hash")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_REQUEST))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.algorithm").value("SHA-256"))
                .andExpect(jsonPath("$.payloadSizeKb").value(8))
                .andExpect(jsonPath("$.iterations").value(250))
                .andExpect(jsonPath("$.digestHex").isNotEmpty())
                .andExpect(jsonPath("$.durationMicros").value(org.hamcrest.Matchers.greaterThan(0)))
                .andExpect(jsonPath("$.threadModel").value(expectedThreadModel()));
    }

    @Test
    void shouldRejectInvalidRequest() throws Exception {
        mockMvc.perform(post("/compute/hash")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "payloadSizeKb": 8,
                                  "iterations": 250
                                }
                                """))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/compute/hash")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "algorithm": "SHA-1",
                                  "payloadSizeKb": 8,
                                  "iterations": 250
                                }
                                """))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/compute/hash")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "algorithm": "SHA-256",
                                  "payloadSizeKb": 0,
                                  "iterations": 250
                                }
                                """))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/compute/hash")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "algorithm": "SHA-256",
                                  "payloadSizeKb": 8,
                                  "iterations": 0
                                }
                                """))
                .andExpect(status().isBadRequest());
    }

    @Test
    void shouldProduceDeterministicDigestForSameRequest() throws Exception {
        String first = executeValidRequest();
        String second = executeValidRequest();

        assertThat(extractDigest(first)).isEqualTo(extractDigest(second));
        assertThat(first).contains("\"threadModel\":\"" + expectedThreadModel() + "\"");
        assertThat(second).contains("\"threadModel\":\"" + expectedThreadModel() + "\"");
    }

    protected abstract String expectedThreadModel();

    private String executeValidRequest() throws Exception {
        return mockMvc.perform(post("/compute/hash")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_REQUEST))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
    }

    private String extractDigest(String responseBody) {
        Matcher matcher = DIGEST_PATTERN.matcher(responseBody);
        assertThat(matcher.find()).isTrue();
        return matcher.group(1);
    }
}
