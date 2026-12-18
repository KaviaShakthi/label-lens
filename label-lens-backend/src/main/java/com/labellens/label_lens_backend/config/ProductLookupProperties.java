package com.labellens.label_lens_backend.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "labellens.products")
public record ProductLookupProperties(
        boolean enabled,
        String userAgent,
        int timeoutSeconds,
        String foodSearchUrl,
        String foodApiUrl,
        String beautyApiUrl
) {

    public ProductLookupProperties {
        timeoutSeconds = timeoutSeconds <= 0 ? 15 : timeoutSeconds;
        userAgent = userAgent == null || userAgent.isBlank() ? "LabelLens/1.0" : userAgent;
    }
}
