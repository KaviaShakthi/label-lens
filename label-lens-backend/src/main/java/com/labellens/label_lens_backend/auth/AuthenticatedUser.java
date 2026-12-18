package com.labellens.label_lens_backend.auth;

/** The authenticated principal placed in the security context for each request. */
public record AuthenticatedUser(Long id, String email) {
}
