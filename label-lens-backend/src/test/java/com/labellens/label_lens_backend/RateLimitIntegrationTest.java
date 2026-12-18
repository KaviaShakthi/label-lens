package com.labellens.label_lens_backend;

import com.labellens.label_lens_backend.support.FakeGroqServer;
import com.labellens.label_lens_backend.support.FakeGroqServer.Reply;
import com.labellens.label_lens_backend.support.Fixtures;
import com.labellens.label_lens_backend.support.TestSessions;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Map;

import static com.labellens.label_lens_backend.support.TestSessions.as;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** One analysis per minute per user, enforced by the backend, with a controllable clock. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(RateLimitIntegrationTest.ClockConfig.class)
class RateLimitIntegrationTest {

    static final FakeGroqServer LLM;

    static {
        try {
            LLM = new FakeGroqServer();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    public static class MutableClock extends Clock {
        volatile Instant now = Instant.parse("2026-12-18T14:00:00Z");

        public void advanceSeconds(long seconds) {
            now = now.plusSeconds(seconds);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    @TestConfiguration
    static class ClockConfig {
        @Bean
        @Primary
        MutableClock mutableClock() {
            return new MutableClock();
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

    @Autowired
    MutableClock clock;

    @BeforeEach
    void reset() {
        LLM.reset();
        router.clearCooldowns();
    }

    private String body() {
        return json.writeValueAsString(Map.of("category", "cosmetic", "ingredientsText", Fixtures.INGREDIENTS));
    }

    @Test
    void secondAnalysisWithinAMinuteIsRejectedAndAllowedAfterwards() throws Exception {
        Cookie session = TestSessions.register(mvc, json);
        LLM.enqueueContent(Fixtures.ANALYSIS);
        mvc.perform(as(post("/api/analyze"), session).content(body())).andExpect(status().isCreated());

        mvc.perform(as(post("/api/analyze"), session).content(body()))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "60"))
                .andExpect(jsonPath("$.code").value("ANALYSIS_RATE_LIMITED"))
                .andExpect(jsonPath("$.retryAfterSeconds").value(60))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("one analysis every minute")));
        mvc.perform(get("/api/analyze/rate-limit").cookie(session))
                .andExpect(jsonPath("$.intervalSeconds").value(60)).andExpect(jsonPath("$.retryAfterSeconds").value(60));

        clock.advanceSeconds(59);
        mvc.perform(as(post("/api/analyze"), session).content(body()))
                .andExpect(status().isTooManyRequests()).andExpect(header().string("Retry-After", "1"));

        clock.advanceSeconds(1);
        LLM.enqueueContent(Fixtures.ANALYSIS);
        mvc.perform(as(post("/api/analyze"), session).content(body())).andExpect(status().isCreated());
        org.assertj.core.api.Assertions.assertThat(LLM.requests()).hasSize(2); // rejected requests never reached the LLM
    }

    @Test
    void limitIsPerUser() throws Exception {
        Cookie first = TestSessions.register(mvc, json);
        Cookie second = TestSessions.register(mvc, json);
        LLM.enqueueContent(Fixtures.ANALYSIS);
        mvc.perform(as(post("/api/analyze"), first).content(body())).andExpect(status().isCreated());
        LLM.enqueueContent(Fixtures.ANALYSIS);
        mvc.perform(as(post("/api/analyze"), second).content(body())).andExpect(status().isCreated());
    }

    @Test
    void failedAnalysesCountTowardsTheLimitByDefault() throws Exception {
        Cookie session = TestSessions.register(mvc, json);
        LLM.enqueue(new Reply(500, "{}", Map.of(), 0));
        LLM.enqueue(new Reply(500, "{}", Map.of(), 0));
        mvc.perform(as(post("/api/analyze"), session).content(body()))
                .andExpect(status().isServiceUnavailable())
                .andExpect(header().string("Retry-After", "60"));
        mvc.perform(as(post("/api/analyze"), session).content(body())).andExpect(status().isTooManyRequests());
    }
}
