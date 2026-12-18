package com.labellens.label_lens_backend.scan;

import com.labellens.label_lens_backend.common.ApiException;
import com.labellens.label_lens_backend.config.RateLimitProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

/**
 * Enforces ONE analysis per configured interval (ANALYSIS_RATE_LIMIT_SECONDS) per user.
 * <p>
 * The slot is taken with a single conditional UPDATE on the user's row. In MySQL/InnoDB the
 * UPDATE takes a row lock and re-evaluates the condition on the latest committed value, so of
 * two concurrent requests exactly one succeeds, also across several application instances.
 * The column is intentionally not mapped in the JPA entity so an unrelated entity save can
 * never overwrite it.
 */
@Component
public class AnalysisRateLimiter {

    private static final Logger log = LoggerFactory.getLogger(AnalysisRateLimiter.class);

    private final JdbcTemplate jdbc;
    private final RateLimitProperties properties;
    private final Clock clock;

    public AnalysisRateLimiter(JdbcTemplate jdbc, RateLimitProperties properties, Clock clock) {
        this.jdbc = jdbc;
        this.properties = properties;
        this.clock = clock;
    }

    /** A granted slot; pass it to {@link #release} to refund on failure (if the policy allows). */
    public record Permit(Long userId, Instant startedAt) {
    }

    public record Status(long intervalSeconds, long retryAfterSeconds) {
    }

    public Permit acquire(Long userId) {
        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        Instant cutoff = now.minusSeconds(properties.analysisIntervalSeconds());
        int updated = jdbc.update(
                "UPDATE app_users SET last_analysis_started_at = ? "
                        + "WHERE id = ? AND (last_analysis_started_at IS NULL OR last_analysis_started_at <= ?)",
                Timestamp.from(now), userId, Timestamp.from(cutoff));
        if (updated == 1) {
            return new Permit(userId, now);
        }
        long wait = retryAfterSeconds(userId, now);
        log.info("Analysis rate limit hit for user {} ({}s remaining)", userId, wait);
        throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "ANALYSIS_RATE_LIMITED",
                "You can start one analysis every " + describe(properties.analysisIntervalSeconds())
                        + ". Please wait " + wait + " second" + (wait == 1 ? "" : "s") + " before analysing another product.",
                wait, null);
    }

    /**
     * Called when an accepted analysis fails on the server side. With ANALYSIS_RATE_LIMIT_REFUND_ON_FAILURE=true
     * the slot is given back so the user can retry immediately; otherwise every attempt counts.
     * Returns the seconds the user still has to wait (0 when refunded).
     */
    public long onFailure(Permit permit) {
        if (properties.refundOnFailure()) {
            jdbc.update("UPDATE app_users SET last_analysis_started_at = NULL WHERE id = ? AND last_analysis_started_at = ?",
                    permit.userId(), Timestamp.from(permit.startedAt()));
            return 0;
        }
        return retryAfterSeconds(permit.userId(), clock.instant());
    }

    public Status status(Long userId) {
        return new Status(properties.analysisIntervalSeconds(), retryAfterSeconds(userId, clock.instant()));
    }

    private long retryAfterSeconds(Long userId, Instant now) {
        Timestamp last = jdbc.query("SELECT last_analysis_started_at FROM app_users WHERE id = ?",
                rs -> rs.next() ? rs.getTimestamp(1) : null, userId);
        if (last == null) {
            return 0;
        }
        Instant next = last.toInstant().plusSeconds(properties.analysisIntervalSeconds());
        long millis = Duration.between(now, next).toMillis();
        return millis <= 0 ? 0 : (long) Math.ceil(millis / 1000.0);
    }

    private static String describe(long seconds) {
        if (seconds == 60) {
            return "minute";
        }
        return seconds % 60 == 0 ? (seconds / 60) + " minutes" : seconds + " seconds";
    }
}
