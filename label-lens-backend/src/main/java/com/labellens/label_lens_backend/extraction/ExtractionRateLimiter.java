package com.labellens.label_lens_backend.extraction;

import com.labellens.label_lens_backend.common.ApiException;
import com.labellens.label_lens_backend.config.RateLimitProperties;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Sliding-window limit on image uploads per user (protects OCR CPU and vision-model quota).
 * In-memory and per instance; the analysis limit itself is enforced in the database.
 */
@Component
public class ExtractionRateLimiter {

    private static final Duration WINDOW = Duration.ofMinutes(1);

    private final RateLimitProperties properties;
    private final Clock clock;
    private final Map<Long, Deque<Instant>> windows = new ConcurrentHashMap<>();

    public ExtractionRateLimiter(RateLimitProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
    }

    public void acquire(Long userId) {
        Instant now = clock.instant();
        long[] retryAfter = {0};
        windows.compute(userId, (id, deque) -> {
            Deque<Instant> window = deque == null ? new ArrayDeque<>() : deque;
            while (!window.isEmpty() && !window.peekFirst().isAfter(now.minus(WINDOW))) {
                window.pollFirst();
            }
            if (window.size() >= properties.extractionsPerMinute()) {
                retryAfter[0] = Math.max(1, Duration.between(now, window.peekFirst().plus(WINDOW)).toSeconds() + 1);
            } else {
                window.addLast(now);
            }
            return window;
        });
        if (retryAfter[0] > 0) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "EXTRACTION_RATE_LIMITED",
                    "Too many photos uploaded in a short time. Please wait " + retryAfter[0] + " seconds.",
                    retryAfter[0], null);
        }
    }
}
