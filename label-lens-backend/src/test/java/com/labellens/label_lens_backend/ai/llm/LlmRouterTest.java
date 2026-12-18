package com.labellens.label_lens_backend.ai.llm;

import com.labellens.label_lens_backend.common.ApiException;
import com.labellens.label_lens_backend.config.LlmProperties;
import com.labellens.label_lens_backend.support.FakeGroqServer;
import com.labellens.label_lens_backend.support.FakeGroqServer.Reply;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LlmRouterTest {

    private FakeGroqServer primaryServer;
    private FakeGroqServer fallbackServer;
    private MutableClock clock;

    static class MutableClock extends Clock {
        Instant now = Instant.parse("2026-12-18T10:00:00Z");

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    @BeforeEach
    void setUp() throws Exception {
        primaryServer = new FakeGroqServer();
        fallbackServer = new FakeGroqServer();
        clock = new MutableClock();
    }

    @AfterEach
    void tearDown() {
        primaryServer.close();
        fallbackServer.close();
    }

    private static class NoSleepProvider extends OpenAiCompatibleProvider {
        NoSleepProvider(LlmProperties.Provider config) {
            super(config, JsonMapper.builder().build());
        }

        @Override
        protected void sleep(long millis) {
        }
    }

    private LlmRouter router(boolean fallbackVision, int cooldownSeconds) {
        LlmProperties.Provider primary = new LlmProperties.Provider("groq", "pk", primaryServer.url(), "text-a",
                "vision-a", 2, 1, 4096, true);
        LlmProperties.Provider fallback = new LlmProperties.Provider("gemini", "fk", fallbackServer.url(), "text-b",
                fallbackVision ? "vision-b" : null, 2, 0, 4096, true);
        LlmRouter router = new LlmRouter(List.of(new NoSleepProvider(primary), new NoSleepProvider(fallback)), clock,
                Duration.ofSeconds(cooldownSeconds), 1) {
            @Override
            protected void sleep(long millis) {
            }
        };
        return router;
    }

    private static LlmRequest text() {
        return LlmRequest.text("test", "system", "user", 100, 0.1);
    }

    private static LlmRequest vision() {
        return new LlmRequest("test", "system", "read", List.of(new LlmImage("image/jpeg", new byte[]{1, 2, 3})), 100, 0);
    }

    @Test
    void primaryAnswersWhenHealthy() {
        primaryServer.enqueueContent("{\"ok\":1}");
        LlmResponse response = router(false, 30).complete(text());
        assertThat(response.provider()).isEqualTo("groq");
        assertThat(response.fallbackUsed()).isFalse();
        assertThat(fallbackServer.requests()).isEmpty();
    }

    @Test
    void rateLimitedPrimaryFallsBackImmediately() {
        primaryServer.enqueue(new Reply(429, "{}", Map.of("retry-after", "40"), 0));
        fallbackServer.enqueueContent("{\"ok\":2}");
        LlmResponse response = router(false, 30).complete(text());
        assertThat(response.provider()).isEqualTo("gemini");
        assertThat(response.fallbackUsed()).isTrue();
        assertThat(primaryServer.requests()).hasSize(1);
        assertThat(fallbackServer.requests().get(0)).contains("\"model\":\"text-b\"");
    }

    @Test
    void outageAndTimeoutFallBack() {
        primaryServer.enqueue(new Reply(503, "{}", Map.of(), 0));
        primaryServer.enqueue(new Reply(502, "{}", Map.of(), 0));
        fallbackServer.enqueueContent("{\"ok\":3}");
        assertThat(router(false, 0).complete(text()).provider()).isEqualTo("gemini");
        assertThat(primaryServer.requests()).hasSize(2); // one limited retry, then fallback

        primaryServer.reset();
        fallbackServer.reset();
        primaryServer.enqueue(new Reply(200, FakeGroqServer.completion("{}", "stop"), Map.of(), 3000));
        fallbackServer.enqueueContent("{\"ok\":4}");
        assertThat(router(false, 0).complete(text()).provider()).isEqualTo("gemini");
    }

    @Test
    void bothFailingGivesClearErrors() {
        primaryServer.enqueue(new Reply(500, "{}", Map.of(), 0));
        primaryServer.enqueue(new Reply(500, "{}", Map.of(), 0));
        fallbackServer.enqueue(new Reply(500, "{}", Map.of(), 0));
        assertThatThrownBy(() -> router(false, 0).complete(text())).isInstanceOfSatisfying(ApiException.class, e -> {
            assertThat(e.getStatus().value()).isEqualTo(503);
            assertThat(e.getCode()).isEqualTo("AI_UNAVAILABLE");
        });

        primaryServer.reset();
        fallbackServer.reset();
        primaryServer.enqueue(new Reply(429, "{}", Map.of("retry-after", "50"), 0));
        fallbackServer.enqueue(new Reply(429, "{}", Map.of("retry-after", "20"), 0));
        assertThatThrownBy(() -> router(false, 0).complete(text())).isInstanceOfSatisfying(ApiException.class, e -> {
            assertThat(e.getStatus().value()).isEqualTo(429);
            assertThat(e.getRetryAfterSeconds()).isEqualTo(20L);
        });
    }

    @Test
    void imagesAreNeverSentToProvidersWithoutAVisionModel() {
        primaryServer.enqueue(new Reply(503, "{}", Map.of(), 0));
        primaryServer.enqueue(new Reply(503, "{}", Map.of(), 0));
        assertThatThrownBy(() -> router(false, 0).complete(vision())).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getCode()).isEqualTo("VISION_UNAVAILABLE"));
        assertThat(fallbackServer.requests()).isEmpty();
        assertThat(primaryServer.requests().get(0)).contains("\"model\":\"vision-a\"").contains("image_url");
    }

    @Test
    void visionFallsBackToSecondVisionProvider() {
        primaryServer.enqueue(new Reply(429, "{}", Map.of(), 0));
        fallbackServer.enqueueContent("{\"ingredientsText\":\"x\"}");
        LlmResponse response = router(true, 30).complete(vision());
        assertThat(response.provider()).isEqualTo("gemini");
        assertThat(fallbackServer.requests().get(0)).contains("\"model\":\"vision-b\"");
    }

    @Test
    void providerRejectingImagesIsDisabledForVision() {
        primaryServer.enqueue(new Reply(400, "{\"error\":{\"message\":\"This model does not support image input\"}}", Map.of(), 0));
        fallbackServer.enqueueContent("{\"ingredientsText\":\"x\"}");
        LlmRouter router = router(true, 30);
        assertThat(router.complete(vision()).provider()).isEqualTo("gemini");
        fallbackServer.enqueueContent("{\"ingredientsText\":\"y\"}");
        router.complete(vision());
        assertThat(primaryServer.requests()).hasSize(1); // not asked again
    }

    @Test
    void failedPrimaryIsSkippedDuringCooldownThenRetried() {
        LlmRouter router = router(false, 30);
        primaryServer.enqueue(new Reply(429, "{}", Map.of("retry-after", "30"), 0));
        fallbackServer.enqueueContent("{\"a\":1}");
        router.complete(text());
        fallbackServer.enqueueContent("{\"a\":2}");
        assertThat(router.complete(text()).provider()).isEqualTo("gemini");
        assertThat(primaryServer.requests()).hasSize(1);

        clock.now = clock.now.plusSeconds(31);
        primaryServer.enqueueContent("{\"a\":3}");
        LlmResponse back = router.complete(text());
        assertThat(back.provider()).isEqualTo("groq");
        assertThat(back.fallbackUsed()).isFalse();
    }

    @Test
    void notConfiguredIsReported() {
        LlmRouter empty = new LlmRouter(List.of(new NoSleepProvider(new LlmProperties.Provider("groq", "", "", "", "",
                1, 0, 10, true))), clock, Duration.ZERO, 1);
        assertThatThrownBy(() -> empty.complete(text())).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getCode()).isEqualTo("AI_NOT_CONFIGURED"));
        assertThat(empty.textAvailable()).isFalse();
        assertThat(empty.visionAvailable()).isFalse();
    }
}
