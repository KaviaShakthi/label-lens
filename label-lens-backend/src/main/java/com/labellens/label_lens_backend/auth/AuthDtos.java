package com.labellens.label_lens_backend.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;

public final class AuthDtos {

    private AuthDtos() {
    }

    public record RegisterRequest(
            @NotBlank(message = "Email is required.")
            @Email(message = "Enter a valid email address.")
            @Size(max = 254)
            String email,

            @NotBlank(message = "Password is required.")
            @Size(min = 8, max = 128, message = "Password must be 8-128 characters.")
            String password,

            @Size(max = 80, message = "Name must be 80 characters or fewer.")
            String displayName
    ) {
    }

    public record LoginRequest(
            @NotBlank(message = "Email is required.") @Size(max = 254) String email,
            @NotBlank(message = "Password is required.") @Size(max = 128) String password
    ) {
    }

    public record UserDto(Long id, String email, String displayName, Instant createdAt) {
        static UserDto from(AppUser user) {
            return new UserDto(user.getId(), user.getEmail(), user.getDisplayName(), user.getCreatedAt());
        }
    }

    /** Internal result of signing in: the raw token is only ever written to the HttpOnly cookie. */
    public record IssuedSession(String rawToken, Instant expiresAt, UserDto user) {
    }

    /** Response body after sign-in/registration. Contains no token. */
    public record SessionResponse(UserDto user, Instant expiresAt) {
    }

    public record CsrfResponse(String headerName, String token) {
    }

    public record UpdateAccountRequest(
            @Size(max = 80, message = "Name must be 80 characters or fewer.") String displayName
    ) {
    }

    public record ChangePasswordRequest(
            @NotBlank(message = "Current password is required.") @Size(max = 128) String currentPassword,
            @NotBlank(message = "New password is required.")
            @Size(min = 8, max = 128, message = "Password must be 8-128 characters.")
            String newPassword
    ) {
    }

    public record DeleteAccountRequest(
            @NotBlank(message = "Password is required to delete your account.") @Size(max = 128) String password
    ) {
    }
}
