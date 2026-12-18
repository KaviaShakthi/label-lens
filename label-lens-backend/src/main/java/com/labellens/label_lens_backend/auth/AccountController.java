package com.labellens.label_lens_backend.auth;

import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/account")
public class AccountController {

    private final AuthService authService;
    private final SessionCookies sessionCookies;

    public AccountController(AuthService authService, SessionCookies sessionCookies) {
        this.authService = authService;
        this.sessionCookies = sessionCookies;
    }

    @PutMapping
    public AuthDtos.UserDto update(@AuthenticationPrincipal AuthenticatedUser user,
                                   @Valid @RequestBody AuthDtos.UpdateAccountRequest request) {
        return authService.updateAccount(user.id(), request);
    }

    /** Changes the password, ends all other sessions and issues a fresh cookie for this browser. */
    @PutMapping("/password")
    public ResponseEntity<AuthDtos.SessionResponse> changePassword(@AuthenticationPrincipal AuthenticatedUser user,
                                                                   @Valid @RequestBody AuthDtos.ChangePasswordRequest request) {
        AuthDtos.IssuedSession session = authService.changePassword(user.id(), request);
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, sessionCookies.create(session.rawToken(), session.expiresAt()))
                .body(new AuthDtos.SessionResponse(session.user(), session.expiresAt()));
    }

    @PostMapping("/logout-all")
    public ResponseEntity<Void> logoutEverywhere(@AuthenticationPrincipal AuthenticatedUser user) {
        authService.logoutEverywhere(user.id());
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, sessionCookies.clear()).build();
    }

    @DeleteMapping
    public ResponseEntity<Void> delete(@AuthenticationPrincipal AuthenticatedUser user,
                                       @Valid @RequestBody AuthDtos.DeleteAccountRequest request) {
        authService.deleteAccount(user.id(), request);
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, sessionCookies.clear()).build();
    }
}
