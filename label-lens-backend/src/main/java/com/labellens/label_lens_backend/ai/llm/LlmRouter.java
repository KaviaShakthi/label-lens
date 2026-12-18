package com.labellens.label_lens_backend.ai.llm;

import com.labellens.label_lens_backend.ai.llm.LlmProviderException.Kind;
import com.labellens.label_lens_backend.common.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Sends a request to the first healthy provider in priority order (primary, then secondary)
 * and falls back automatically on rate limits, timeouts, outages and provider errors.
 * <ul>
 *     <li>Image requests only ever go to providers with a configured vision model.</li>
 *     <li>A provider that just failed is put in a short cooldown so later requests skip it.</li>
 *     <li>Each provider is called at most once per request (plus its own limited retries for
 *     transient errors), so a request can never loop or create duplicate analyses.</li>
 * </ul>
 */
public class LlmRouter {

    private static final Logger log = LoggerFactory.getLogger(LlmRouter.class);

    private final List<LlmProvider> providers;
    private final Clock clock;
    private final Duration failureCooldown;
    private final long maxRetryWaitSeconds;
    private final Map<String, Cooldown> cooldowns = new ConcurrentHashMap<>();

    public LlmRouter(List<LlmProvider> providers, Clock clock, Duration failureCooldown, long maxRetryWaitSeconds) {
        this.providers = List.copyOf(providers);
        this.clock = clock;
        this.failureCooldown = failureCooldown;
        this.maxRetryWaitSeconds = maxRetryWaitSeconds;
    }

    private record Cooldown(Instant until, Kind reason) {
    }

    public record ProviderStatus(String name, boolean configured, boolean visionAvailable, String textModel,
                                 String visionModel, Instant coolingDownUntil) {
    }

    public LlmResponse complete(LlmRequest request) {
        boolean vision = request.requiresVision();
        List<LlmProvider> eligible = providers.stream()
                .filter(p -> vision ? p.supportsVision() : p.isConfigured())
                .toList();
        if (eligible.isEmpty()) {
            throw vision
                    ? new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "VISION_NOT_AVAILABLE",
                    "No vision-capable AI model is configured, so the image could not be read by AI.")
                    : new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "AI_NOT_CONFIGURED",
                    "AI analysis is not configured on the server. The administrator must set the LLM API keys.");
        }

        Instant now = clock.instant();
        List<LlmProvider> ready = eligible.stream().filter(p -> !coolingDown(p, now)).toList();
        if (ready.isEmpty()) {
            long wait = eligible.stream().mapToLong(p -> secondsUntil(cooldowns.get(p.name()).until(), now)).min().orElse(30);
            boolean allRateLimited = eligible.stream().allMatch(p -> cooldowns.get(p.name()).reason() == Kind.RATE_LIMITED);
            log.warn("All {} LLM providers are cooling down [{}]; failing fast for {}s",
                    vision ? "vision" : "text", request.purpose(), wait);
            throw allRateLimited ? rateLimited(wait) : unavailable(vision, wait);
        }

        LlmProvider preferred = eligible.get(0);
        List<LlmProviderException> failures = new ArrayList<>();
        for (int index = 0; index < ready.size(); index++) {
            LlmProvider provider = ready.get(index);
            boolean last = index == ready.size() - 1;
            try {
                LlmResponse response = callWithShortRateLimitRetry(provider, request, last);
                cooldowns.remove(provider.name());
                boolean fallback = provider != preferred || preferred != providers.get(0);
                if (fallback) {
                    log.info("LLM fallback used: {} answered [{}] after {}", provider.name(), request.purpose(),
                            failures.isEmpty() ? "primary unavailable/cooling down" : failures.get(0).kind());
                }
                return response.withFallback(fallback);
            } catch (LlmProviderException e) {
                failures.add(e);
                applyCooldown(provider, e);
                log.warn("LLM provider {} failed [{}]: {}{}", provider.name(), request.purpose(), e.kind(),
                        last ? "" : " -> trying next provider");
            }
        }
        throw aggregate(failures, vision);
    }

    /** One short wait-and-retry on a rate limit, only when no other provider is left to try. */
    private LlmResponse callWithShortRateLimitRetry(LlmProvider provider, LlmRequest request, boolean last) {
        try {
            return provider.complete(request);
        } catch (LlmProviderException e) {
            Long retryAfter = e.retryAfterSeconds();
            if (last && e.kind() == Kind.RATE_LIMITED && retryAfter != null && retryAfter <= maxRetryWaitSeconds) {
                log.info("LLM {} rate limited; waiting {}s once before retrying", provider.name(), retryAfter);
                sleep(retryAfter * 1000 + 250);
                return provider.complete(request);
            }
            throw e;
        }
    }

    private void applyCooldown(LlmProvider provider, LlmProviderException e) {
        Duration duration = switch (e.kind()) {
            case RATE_LIMITED -> e.retryAfterSeconds() != null
                    ? Duration.ofSeconds(Math.min(Math.max(e.retryAfterSeconds(), 1), 300)) : failureCooldown;
            case TIMEOUT, UNAVAILABLE, EMPTY_RESPONSE -> failureCooldown;
            case AUTH_FAILED, MODEL_NOT_FOUND -> Duration.ofMinutes(5);
            default -> Duration.ZERO;
        };
        if (!duration.isZero() && !duration.isNegative()) {
            cooldowns.put(provider.name(), new Cooldown(clock.instant().plus(duration), e.kind()));
        }
    }

    private boolean coolingDown(LlmProvider provider, Instant now) {
        Cooldown cooldown = cooldowns.get(provider.name());
        if (cooldown == null) {
            return false;
        }
        if (!cooldown.until().isAfter(now)) {
            cooldowns.remove(provider.name());
            return false;
        }
        return true;
    }

    private ApiException aggregate(List<LlmProviderException> failures, boolean vision) {
        if (failures.stream().allMatch(f -> f.kind() == Kind.RATE_LIMITED)) {
            long wait = failures.stream().map(LlmProviderException::retryAfterSeconds)
                    .filter(java.util.Objects::nonNull).mapToLong(Long::longValue).min().orElse(30);
            return rateLimited(Math.max(1, wait));
        }
        if (failures.stream().allMatch(f -> f.kind() == Kind.INVALID_JSON_OUTPUT)) {
            return new ApiException(HttpStatus.BAD_GATEWAY, "AI_INVALID_RESPONSE",
                    "The AI could not produce a valid response. Please try again.");
        }
        if (failures.stream().allMatch(f -> f.kind() == Kind.TIMEOUT)) {
            return new ApiException(HttpStatus.GATEWAY_TIMEOUT, "AI_TIMEOUT",
                    "The AI service took too long to respond. Please try again.");
        }
        return unavailable(vision, failureCooldown.toSeconds());
    }

    private static ApiException rateLimited(long seconds) {
        return new ApiException(HttpStatus.TOO_MANY_REQUESTS, "AI_RATE_LIMITED",
                "The AI services are busy right now (rate limit reached). Please try again in about "
                        + seconds + (seconds == 1 ? " second." : " seconds."), seconds, null);
    }

    private static ApiException unavailable(boolean vision, long seconds) {
        return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, vision ? "VISION_UNAVAILABLE" : "AI_UNAVAILABLE",
                vision ? "The AI image reader is temporarily unavailable. Please try again shortly or type the ingredients."
                        : "The AI services are temporarily unavailable. Please try again shortly.",
                Math.max(1, seconds), null);
    }

    private static long secondsUntil(Instant until, Instant now) {
        return Math.max(1, (long) Math.ceil(Duration.between(now, until).toMillis() / 1000.0));
    }

    /** Clears all provider cooldowns (e.g. after fixing a provider configuration, or between tests). */
    public void clearCooldowns() {
        cooldowns.clear();
    }

    public boolean textAvailable() {
        return providers.stream().anyMatch(LlmProvider::isConfigured);
    }

    public boolean visionAvailable() {
        return providers.stream().anyMatch(LlmProvider::supportsVision);
    }

    public List<ProviderStatus> status() {
        Instant now = clock.instant();
        return providers.stream().map(p -> {
            Cooldown cooldown = cooldowns.get(p.name());
            return new ProviderStatus(p.name(), p.isConfigured(), p.supportsVision(), p.textModel(), p.visionModel(),
                    cooldown != null && cooldown.until().isAfter(now) ? cooldown.until() : null);
        }).toList();
    }

    protected void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
