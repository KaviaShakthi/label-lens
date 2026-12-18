package com.labellens.label_lens_backend.ai.llm;

import com.labellens.label_lens_backend.config.LlmProperties;
import com.labellens.label_lens_backend.support.FakeGroqServer;
import com.labellens.label_lens_backend.support.FakeGroqServer.Reply;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OpenAiCompatibleProviderTest {

    private FakeGroqServer server;
    private OpenAiCompatibleProvider provider;

    @BeforeEach
    void setUp() throws Exception {
        server = new FakeGroqServer();
        provider = new OpenAiCompatibleProvider(new LlmProperties.Provider("groq", "secret-key-123", server.url(),
                "text-model", null, 2, 1, 4096, true), JsonMapper.builder().build()) {
            @Override
            protected void sleep(long millis) {
            }
        };
    }

    @AfterEach
    void tearDown() {
        server.close();
    }

    private LlmResponse call() {
        return provider.complete(LlmRequest.text("t", "system", "user", 100, 0.1));
    }

    private void expectKind(LlmProviderException.Kind kind) {
        assertThatThrownBy(this::call).isInstanceOfSatisfying(LlmProviderException.class,
                e -> assertThat(e.kind()).isEqualTo(kind));
    }

    @Test
    void sendsJsonModeAndNeverPutsTheKeyInTheBody() {
        server.enqueueContent("{\"a\":1}");
        assertThat(call().content()).isEqualTo("{\"a\":1}");
        assertThat(server.requests().get(0)).contains("json_object").contains("text-model").doesNotContain("secret-key-123");
    }

    @Test
    void mapsErrorsToKinds() {
        server.enqueue(new Reply(429, "{}", Map.of("x-ratelimit-reset-tokens", "1m5.2s"), 0));
        assertThatThrownBy(this::call).isInstanceOfSatisfying(LlmProviderException.class, e -> {
            assertThat(e.kind()).isEqualTo(LlmProviderException.Kind.RATE_LIMITED);
            assertThat(e.retryAfterSeconds()).isEqualTo(66L);
        });
        server.enqueue(new Reply(401, "{}", Map.of(), 0));
        expectKind(LlmProviderException.Kind.AUTH_FAILED);
        server.enqueue(new Reply(404, "{}", Map.of(), 0));
        expectKind(LlmProviderException.Kind.MODEL_NOT_FOUND);
        server.enqueue(new Reply(400, "{\"error\":{\"code\":\"json_validate_failed\"}}", Map.of(), 0));
        expectKind(LlmProviderException.Kind.INVALID_JSON_OUTPUT);
        server.enqueue(new Reply(200, "{\"choices\":[]}", Map.of(), 0));
        server.enqueue(new Reply(200, "{\"choices\":[]}", Map.of(), 0));
        expectKind(LlmProviderException.Kind.EMPTY_RESPONSE);
        server.enqueue(new Reply(200, FakeGroqServer.completion("{}", "stop"), Map.of(), 3500));
        expectKind(LlmProviderException.Kind.TIMEOUT);
    }

    @Test
    void transientServerErrorIsRetriedOnce() {
        server.enqueue(new Reply(500, "{}", Map.of(), 0));
        server.enqueueContent("{\"ok\":true}");
        assertThat(call().content()).contains("ok");
        assertThat(server.requests()).hasSize(2);
    }

    @Test
    void parsesGroqResetDurations() {
        assertThat(OpenAiCompatibleProvider.parseDuration("17.145s")).contains(18L);
        assertThat(OpenAiCompatibleProvider.parseDuration("14m24s")).contains(864L);
        assertThat(OpenAiCompatibleProvider.parseDuration("250ms")).contains(1L);
    }
}
