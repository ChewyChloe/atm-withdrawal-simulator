package edu.atm.prototype;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest @AutoConfigureMockMvc
class MockApiTest {
    @Autowired MockMvc mvc;
    @Test void staticPageAndSessionApi() throws Exception {
        mvc.perform(get("/")).andExpect(status().isOk());
        mvc.perform(get("/api/mock/screen")).andExpect(status().isOk()).andExpect(header().string("Cache-Control","no-store"))
            .andExpect(jsonPath("$.mock").value(false)).andExpect(jsonPath("$.balance").isEmpty());
        mvc.perform(post("/api/mock/preview").contentType("application/json").content("{\"screen\":\"card\",\"scenario\":\"normal\"}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.remainingSeconds").value(36));
    }
    @Test void pinAndUnknownPayloadAreNotAcceptedByBackend() throws Exception {
        mvc.perform(post("/api/mock/action").contentType("application/json").content("{\"action\":\"continue\",\"pin\":\"1234\"}"))
            .andExpect(status().isBadRequest());
        mvc.perform(post("/api/mock/preview").contentType("application/json").content("{\"screen\":\"bogus\",\"scenario\":\"normal\"}"))
            .andExpect(status().isBadRequest());
    }
}
