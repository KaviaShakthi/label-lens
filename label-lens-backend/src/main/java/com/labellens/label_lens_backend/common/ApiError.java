package com.labellens.label_lens_backend.common;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;
import java.util.List;

/** Consistent JSON error body returned by every endpoint. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiError(
        int status,
        String error,
        String code,
        String message,
        List<FieldViolation> fieldErrors,
        Long retryAfterSeconds,
        Instant timestamp,
        String path
) {
    public record FieldViolation(String field, String message) {
    }
}
