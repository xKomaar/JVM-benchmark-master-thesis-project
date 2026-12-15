package thesisbench.servlet;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"virtual", "pinning"})
class VirtualPinningExperimentIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void shouldRunSyncBadMode() throws Exception {
        mockMvc.perform(get("/pinning/test")
                        .queryParam("mode", "sync-bad")
                        .queryParam("delayMs", "50"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mode").value("sync-bad"))
                .andExpect(jsonPath("$.delayMs").value(50))
                .andExpect(jsonPath("$.threadModel").value("virtual"))
                .andExpect(jsonPath("$.message").value("pinning experiment executed"));
    }

    @Test
    void shouldRunSyncGoodMode() throws Exception {
        mockMvc.perform(get("/pinning/test")
                        .queryParam("mode", "sync-good")
                        .queryParam("delayMs", "50"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mode").value("sync-good"))
                .andExpect(jsonPath("$.delayMs").value(50))
                .andExpect(jsonPath("$.threadModel").value("virtual"))
                .andExpect(jsonPath("$.message").value("pinning experiment executed"));
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void shouldRunNativePinMode() throws Exception {
        mockMvc.perform(get("/pinning/test")
                        .queryParam("mode", "native-pin")
                        .queryParam("delayMs", "50"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mode").value("native-pin"))
                .andExpect(jsonPath("$.delayMs").value(50))
                .andExpect(jsonPath("$.threadModel").value("virtual"))
                .andExpect(jsonPath("$.message").value("pinning experiment executed"));
    }

    @Test
    void shouldRejectInvalidParameters() throws Exception {
        mockMvc.perform(get("/pinning/test"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/pinning/test")
                        .queryParam("mode", "invalid"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/pinning/test")
                        .queryParam("mode", "sync-bad")
                        .queryParam("delayMs", "-1"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/pinning/test")
                        .queryParam("mode", "sync-good")
                        .queryParam("delayMs", "5001"))
                .andExpect(status().isBadRequest());
    }
}
