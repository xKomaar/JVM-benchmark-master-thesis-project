package thesisbench.servlet;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"platform", "startup"})
class PlatformStartupReadyEndpointTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void shouldReturnPlatformReadyResponseForStartupSlice() throws Exception {
        mockMvc.perform(get("/health/ready"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.app").value("app-servlet"))
                .andExpect(jsonPath("$.mode").value("platform"));
    }

    @Test
    void shouldExposeOnlyMinimalStartupSlice() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/compute/hash")
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {"algorithm":"SHA-256","payloadSizeKb":8,"iterations":10}
                                """))
                .andExpect(status().isNotFound());

        mockMvc.perform(post("/memory/transform")
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {"topN":1,"records":[]}
                                """))
                .andExpect(status().isNotFound());
    }
}
