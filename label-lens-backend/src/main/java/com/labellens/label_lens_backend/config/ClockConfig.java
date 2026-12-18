package com.labellens.label_lens_backend.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

@Configuration
public class ClockConfig {

    /** Injected wherever time matters (rate limiting, expiry) so tests can control it. */
    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
