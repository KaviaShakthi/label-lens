package com.labellens.label_lens_backend.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param analysisIntervalSeconds minimum time between two analyses started by the same user
 * @param refundOnFailure         when true, an analysis that fails on the server side (AI outage etc.)
 *                                does not consume the user's slot; when false every accepted attempt counts
 * @param extractionsPerMinute    image extraction (OCR) requests allowed per user per minute
 */
@ConfigurationProperties(prefix = "labellens.rate-limit")
public record RateLimitProperties(long analysisIntervalSeconds, boolean refundOnFailure, int extractionsPerMinute) {

    public RateLimitProperties {
        analysisIntervalSeconds = analysisIntervalSeconds <= 0 ? 60 : analysisIntervalSeconds;
        extractionsPerMinute = extractionsPerMinute <= 0 ? 10 : extractionsPerMinute;
    }
}
