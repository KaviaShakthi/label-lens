package com.labellens.label_lens_backend;

import com.labellens.label_lens_backend.support.FakeGroqServer;
import com.labellens.label_lens_backend.support.FakeGroqServer.Reply;
import com.labellens.label_lens_backend.support.Fixtures;
import com.labellens.label_lens_backend.support.TestSessions;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.util.Map;

import static com.labellens.label_lens_backend.support.TestSessions.as;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** ANALYSIS_RATE_LIMIT_REFUND_ON_FAILURE=true: a server-side failure gives the slot back. */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = "labellens.rate-limit.refund-on-failure=true")
class RateLimitRefundPolicyTest {

    static final FakeGroqServer LLM;

    static {
        try {
            LLM = new FakeGroqServer();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @DynamicPropertySource
    static void providers(DynamicPropertyRegistry registry) {
        registry.add("labellens.llm.primary.base-url", LLM::url);
    }

    @AfterAll
    static void stop() {
        LLM.close();
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    com.labellens.label_lens_backend.ai.llm.LlmRouter router;

    @Autowired
    ObjectMapper json;

    @Test
    void failureIsRefundedSuccessIsNot() throws Exception {
        Cookie session = TestSessions.register(mvc, json);
        String body = json.writeValueAsString(Map.of("category", "food", "ingredientsText", Fixtures.INGREDIENTS));
        LLM.enqueue(new Reply(500, "{}", Map.of(), 0));
        LLM.enqueue(new Reply(500, "{}", Map.of(), 0));
        mvc.perform(as(post("/api/analyze"), session).content(body)).andExpect(status().isServiceUnavailable());
        LLM.enqueueContent(Fixtures.ANALYSIS);
        mvc.perform(as(post("/api/analyze"), session).content(body)).andExpect(status().isCreated());
        mvc.perform(as(post("/api/analyze"), session).content(body)).andExpect(status().isTooManyRequests());
    }
}
