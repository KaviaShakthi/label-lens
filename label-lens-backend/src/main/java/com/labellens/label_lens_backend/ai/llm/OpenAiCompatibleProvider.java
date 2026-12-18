package com.labellens.label_lens_backend.ai.llm;

import com.labellens.label_lens_backend.ai.llm.LlmProviderException.Kind;
import com.labellens.label_lens_backend.config.LlmProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Provider for any OpenAI-compatible Chat Completions endpoint (Groq, Google Gemini's
 * OpenAI compatibility layer, OpenAI, OpenRouter, ...). Retries only transient failures
 * (5xx, connection errors, empty responses) a limited number of times; rate limits are
 * reported immediately so the router can switch providers instead of waiting.
 */
public class OpenAiCompatibleProvider implements LlmProvider {

    private static final Logger log = LoggerFactory.getLogger(OpenAiCompatibleProvider.class);
    private static final Pattern DURATION_PART = Pattern.compile("([0-9]+(?:\\.[0-9]+)?)(ms|h|m|s)");

    private final LlmProperties.Provider config;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;
    private volatile boolean visionDisabledAtRuntime;

    public OpenAiCompatibleProvider(LlmProperties.Provider config, ObjectMapper objectMapper) {
        this.config = config;
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    }

    @Override
    public String name() {
        return config.name();
    }

    @Override
    public boolean isConfigured() {
        return config.isConfigured();
    }

    @Override
    public boolean supportsVision() {
        return config.visionConfigured() && !visionDisabledAtRuntime;
    }

    @Override
    public String textModel() {
        return config.model();
    }

    @Override
    public String visionModel() {
        return config.visionModel();
    }

    @Override
    public LlmResponse complete(LlmRequest request) {
        boolean vision = request.requiresVision();
        if (vision ? !supportsVision() : !isConfigured()) {
            throw new LlmProviderException(vision ? Kind.VISION_UNSUPPORTED : Kind.NOT_CONFIGURED, name(),
                    vision ? "No vision-capable model is configured for this provider." : "Provider is not configured.");
        }
        String model = vision ? config.visionModel().strip() : config.model().strip();
        String body = objectMapper.writeValueAsString(buildBody(request, model));
        HttpRequest httpRequest = HttpRequest.newBuilder()
                .uri(URI.create(config.baseUrl().strip()))
                .timeout(Duration.ofSeconds(config.timeoutSeconds()))
                .header("Authorization", "Bearer " + config.apiKey().strip())
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();

        int attempts = config.maxRetries() + 1;
        for (int attempt = 1; attempt <= attempts; attempt++) {
            boolean canRetry = attempt < attempts;
            long started = System.nanoTime();
            HttpResponse<String> response;
            try {
                response = httpClient.send(httpRequest, HttpResponse.BodyHandlers.ofString());
            } catch (HttpTimeoutException e) {
                log.warn("LLM {} ({}) timed out after {}s [{}]", name(), model, config.timeoutSeconds(), request.purpose());
                throw new LlmProviderException(Kind.TIMEOUT, name(), "The provider did not respond in time.", null, e);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new LlmProviderException(Kind.UNAVAILABLE, name(), "The request was interrupted.", null, e);
            } catch (IOException e) {
                log.warn("LLM {} connection failed (attempt {}/{}): {}", name(), attempt, attempts, e.getClass().getSimpleName());
                if (canRetry) {
                    sleep(1000L * attempt);
                    continue;
                }
                throw new LlmProviderException(Kind.UNAVAILABLE, name(), "The provider could not be reached.", null, e);
            }
            long millis = (System.nanoTime() - started) / 1_000_000;
            int status = response.statusCode();

            if (status >= 200 && status < 300) {
                Optional<LlmResponse> parsed = parse(response.body(), model);
                if (parsed.isPresent()) {
                    LlmResponse result = parsed.get();
                    log.info("LLM {} ({}) ok in {} ms [{}] finish={} tokens={}/{}", name(), model, millis,
                            request.purpose(), result.finishReason(), result.promptTokens(), result.completionTokens());
                    return result;
                }
                log.warn("LLM {} returned an empty completion (attempt {}/{})", name(), attempt, attempts);
                if (canRetry) {
                    continue;
                }
                throw new LlmProviderException(Kind.EMPTY_RESPONSE, name(), "The provider returned an empty response.");
            }

            String errorBody = response.body() == null ? "" : response.body();
            log.warn("LLM {} ({}) HTTP {} in {} ms [{}]: {}", name(), model, status, millis, request.purpose(),
                    summarizeError(errorBody));

            if (status == 429) {
                Long retryAfter = retryAfterSeconds(response).orElse(null);
                throw new LlmProviderException(Kind.RATE_LIMITED, name(), "The provider's rate limit was reached.",
                        retryAfter, null);
            }
            if (status >= 500) {
                if (canRetry) {
                    sleep(1500L * attempt);
                    continue;
                }
                throw new LlmProviderException(Kind.UNAVAILABLE, name(), "The provider returned HTTP " + status + ".");
            }
            if (status == 400 && errorBody.contains("json_validate_failed")) {
                throw new LlmProviderException(Kind.INVALID_JSON_OUTPUT, name(), "The model could not produce valid JSON.");
            }
            if (vision && (status == 400 || status == 404 || status == 422) && looksLikeVisionUnsupported(errorBody)) {
                visionDisabledAtRuntime = true;
                log.warn("LLM {} model {} rejected image input; vision disabled for this provider until restart", name(), model);
                throw new LlmProviderException(Kind.VISION_UNSUPPORTED, name(), "The configured model does not accept images.");
            }
            throw switch (status) {
                case 401, 403 -> new LlmProviderException(Kind.AUTH_FAILED, name(), "The provider rejected the credentials.");
                case 404 -> new LlmProviderException(Kind.MODEL_NOT_FOUND, name(), "The configured model or endpoint was not found.");
                case 413 -> new LlmProviderException(Kind.PAYLOAD_TOO_LARGE, name(), "The request was too large for the provider.");
                default -> new LlmProviderException(Kind.BAD_REQUEST, name(), "The provider rejected the request (HTTP " + status + ").");
            };
        }
        throw new LlmProviderException(Kind.UNAVAILABLE, name(), "The provider did not respond successfully.");
    }

    private ObjectNode buildBody(LlmRequest request, String model) {
        ObjectNode root = objectMapper.createObjectNode();
        root.put("model", model);
        root.put("temperature", request.temperature());
        root.put("max_completion_tokens", Math.min(request.maxTokens(), config.maxCompletionTokens()));
        if (config.jsonMode()) {
            root.putObject("response_format").put("type", "json_object");
        }
        ArrayNode messages = root.putArray("messages");
        ObjectNode system = messages.addObject();
        system.put("role", "system");
        system.put("content", request.systemPrompt());
        ObjectNode user = messages.addObject();
        user.put("role", "user");
        if (request.images().isEmpty()) {
            user.put("content", request.userText());
        } else {
            ArrayNode content = user.putArray("content");
            ObjectNode text = content.addObject();
            text.put("type", "text");
            text.put("text", request.userText());
            for (LlmImage image : request.images()) {
                ObjectNode part = content.addObject();
                part.put("type", "image_url");
                part.putObject("image_url").put("url", image.toDataUrl());
            }
        }
        return root;
    }

    private Optional<LlmResponse> parse(String body, String model) {
        JsonNode root;
        try {
            root = objectMapper.readTree(body);
        } catch (JacksonException e) {
            return Optional.empty();
        }
        JsonNode choices = root.path("choices");
        if (!choices.isArray() || choices.isEmpty()) {
            return Optional.empty();
        }
        JsonNode choice = choices.get(0);
        JsonNode contentNode = choice.path("message").path("content");
        String content = null;
        if (contentNode.isString()) {
            content = contentNode.stringValue();
        } else if (contentNode.isArray()) {
            StringBuilder builder = new StringBuilder();
            contentNode.forEach(part -> {
                if (part.path("text").isString()) {
                    builder.append(part.path("text").stringValue());
                }
            });
            content = builder.toString();
        }
        if (content == null || content.isBlank()) {
            return Optional.empty();
        }
        JsonNode usage = root.path("usage");
        return Optional.of(new LlmResponse(content,
                choice.path("finish_reason").isString() ? choice.path("finish_reason").stringValue() : null,
                usage.path("prompt_tokens").isNumber() ? usage.path("prompt_tokens").intValue() : 0,
                usage.path("completion_tokens").isNumber() ? usage.path("completion_tokens").intValue() : 0,
                name(), root.path("model").isString() ? root.path("model").stringValue() : model, false));
    }

    private static boolean looksLikeVisionUnsupported(String body) {
        String lower = body.toLowerCase(Locale.ROOT);
        return lower.contains("image") && (lower.contains("not support") || lower.contains("unsupported")
                || lower.contains("does not accept") || lower.contains("vision") || lower.contains("multimodal"));
    }

    /** Short error summary for logs: provider error code/type only, never the request. */
    private String summarizeError(String body) {
        try {
            JsonNode error = objectMapper.readTree(body).path("error");
            String code = error.path("code").isString() ? error.path("code").stringValue()
                    : error.path("type").isString() ? error.path("type").stringValue() : "";
            String message = error.path("message").isString() ? error.path("message").stringValue() : "";
            String summary = (code + " " + message).strip();
            return summary.length() > 200 ? summary.substring(0, 200) + "..." : summary;
        } catch (JacksonException e) {
            return body.length() > 120 ? body.substring(0, 120) + "..." : body;
        }
    }

    /** Reads Retry-After, falling back to Groq's x-ratelimit-reset-* headers (e.g. "17.1s", "1m3s"). */
    static Optional<Long> retryAfterSeconds(HttpResponse<?> response) {
        Optional<String> retryAfter = response.headers().firstValue("retry-after");
        if (retryAfter.isPresent()) {
            try {
                return Optional.of((long) Math.ceil(Double.parseDouble(retryAfter.get().strip())));
            } catch (NumberFormatException ignored) {
                // fall through
            }
        }
        for (String header : List.of("x-ratelimit-reset-tokens", "x-ratelimit-reset-requests")) {
            Optional<String> value = response.headers().firstValue(header);
            if (value.isPresent()) {
                Optional<Long> parsed = parseDuration(value.get());
                if (parsed.isPresent()) {
                    return parsed;
                }
            }
        }
        return Optional.empty();
    }

    static Optional<Long> parseDuration(String value) {
        Matcher matcher = DURATION_PART.matcher(value);
        double seconds = 0;
        boolean found = false;
        while (matcher.find()) {
            found = true;
            double amount = Double.parseDouble(matcher.group(1));
            seconds += switch (matcher.group(2)) {
                case "h" -> amount * 3600;
                case "m" -> amount * 60;
                case "ms" -> amount / 1000;
                default -> amount;
            };
        }
        return found ? Optional.of((long) Math.ceil(seconds)) : Optional.empty();
    }

    protected void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
