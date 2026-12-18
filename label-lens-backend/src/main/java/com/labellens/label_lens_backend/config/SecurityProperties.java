package com.labellens.label_lens_backend.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

@ConfigurationProperties(prefix = "labellens.security")
public record SecurityProperties(
        List<String> corsAllowedOrigins,
        long sessionTtlHours,
        String cookieName,
        boolean cookieSecure,
        String cookieSameSite,
        int bcryptStrength,
        boolean hstsEnabled,
        String contentSecurityPolicy
) {

    public SecurityProperties {
        corsAllowedOrigins = corsAllowedOrigins == null ? List.of()
                : corsAllowedOrigins.stream().map(String::strip).filter(s -> !s.isEmpty() && !s.equals("*")).toList();
        sessionTtlHours = sessionTtlHours <= 0 ? 168 : sessionTtlHours;
        cookieName = cookieName == null || cookieName.isBlank() ? "LL_SESSION" : cookieName.strip();
        cookieSameSite = cookieSameSite == null || cookieSameSite.isBlank() ? "Lax" : cookieSameSite.strip();
        bcryptStrength = bcryptStrength < 10 || bcryptStrength > 16 ? 12 : bcryptStrength;
    }
}
