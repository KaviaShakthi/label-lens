package com.labellens.label_lens_backend.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;
    private final SessionCookies sessionCookies;

    public AuthController(AuthService authService, SessionCookies sessionCookies) {
        this.authService = authService;
        this.sessionCookies = sessionCookies;
    }

    /** Issues the CSRF cookie (XSRF-TOKEN) that the SPA echoes back in the X-XSRF-TOKEN header. */
    @GetMapping("/csrf")
    public AuthDtos.CsrfResponse csrf(CsrfToken token) {
        return new AuthDtos.CsrfResponse(token.getHeaderName(), token.getToken());
    }

    @PostMapping("/register")
    public ResponseEntity<AuthDtos.SessionResponse> register(@Valid @RequestBody AuthDtos.RegisterRequest request) {
        return withSession(HttpStatus.CREATED, authService.register(request));
    }

    @PostMapping("/login")
    public ResponseEntity<AuthDtos.SessionResponse> login(@Valid @RequestBody AuthDtos.LoginRequest request) {
        return withSession(HttpStatus.OK, authService.login(request));
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpServletRequest request) {
        authService.logout(sessionCookies.read(request));
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, sessionCookies.clear()).build();
    }

    @GetMapping("/me")
    public AuthDtos.UserDto me(@AuthenticationPrincipal AuthenticatedUser user) {
        return authService.currentUser(user.id());
    }

    private ResponseEntity<AuthDtos.SessionResponse> withSession(HttpStatus status, AuthDtos.IssuedSession session) {
        return ResponseEntity.status(status)
                .header(HttpHeaders.SET_COOKIE, sessionCookies.create(session.rawToken(), session.expiresAt()))
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(new AuthDtos.SessionResponse(session.user(), session.expiresAt()));
    }
}
