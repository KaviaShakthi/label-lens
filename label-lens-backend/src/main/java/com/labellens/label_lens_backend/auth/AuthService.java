package com.labellens.label_lens_backend.auth;

import com.labellens.label_lens_backend.auth.AuthDtos.IssuedSession;
import com.labellens.label_lens_backend.auth.AuthDtos.UserDto;
import com.labellens.label_lens_backend.common.ApiException;
import com.labellens.label_lens_backend.common.TextUtils;
import com.labellens.label_lens_backend.common.InputSanitizer;
import com.labellens.label_lens_backend.config.SecurityProperties;
import com.labellens.label_lens_backend.extraction.LabelExtractionRepository;
import com.labellens.label_lens_backend.profile.UserProfileRepository;
import com.labellens.label_lens_backend.scan.ScanHistoryRepository;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class AuthService {

    private static final int MAX_FAILED_LOGINS = 5;
    private static final Duration LOGIN_LOCK_WINDOW = Duration.ofMinutes(15);
    private static final Duration LAST_USED_UPDATE_INTERVAL = Duration.ofMinutes(5);

    private final AppUserRepository users;
    private final AuthTokenRepository tokens;
    private final UserProfileRepository profiles;
    private final ScanHistoryRepository scans;
    private final LabelExtractionRepository extractions;
    private final PasswordEncoder passwordEncoder;
    private final SecurityProperties securityProperties;
    private final SecureRandom secureRandom = new SecureRandom();
    private final Map<String, FailedLogins> failedLogins = new ConcurrentHashMap<>();

    public AuthService(AppUserRepository users, AuthTokenRepository tokens, UserProfileRepository profiles,
                       ScanHistoryRepository scans, LabelExtractionRepository extractions,
                       PasswordEncoder passwordEncoder, SecurityProperties securityProperties) {
        this.users = users;
        this.tokens = tokens;
        this.profiles = profiles;
        this.scans = scans;
        this.extractions = extractions;
        this.passwordEncoder = passwordEncoder;
        this.securityProperties = securityProperties;
    }

    @Transactional
    public IssuedSession register(AuthDtos.RegisterRequest request) {
        String email = normalizeEmail(request.email());
        validatePasswordStrength(request.password());
        if (users.existsByEmail(email)) {
            throw ApiException.conflict("EMAIL_IN_USE", "An account with this email already exists. Try signing in.");
        }
        AppUser user = new AppUser();
        user.setEmail(email);
        user.setDisplayName(InputSanitizer.clean(request.displayName()));
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setCreatedAt(Instant.now());
        users.save(user);
        return issueToken(user);
    }

    @Transactional
    public IssuedSession login(AuthDtos.LoginRequest request) {
        String email = normalizeEmail(request.email());
        FailedLogins failures = failedLogins.get(email);
        if (failures != null && failures.isLocked()) {
            long wait = Math.max(1, Duration.between(Instant.now(), failures.windowStart.plus(LOGIN_LOCK_WINDOW)).toSeconds());
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_LOGIN_ATTEMPTS",
                    "Too many failed sign-in attempts. Please wait a few minutes and try again.", wait, null);
        }
        Optional<AppUser> user = users.findByEmail(email);
        if (user.isEmpty() || !passwordEncoder.matches(request.password(), user.get().getPasswordHash())) {
            failedLogins.compute(email, (key, existing) -> FailedLogins.recordFailure(existing));
            throw ApiException.unauthorized("Incorrect email or password.");
        }
        failedLogins.remove(email);
        return issueToken(user.get());
    }

    /** Resolves a raw bearer token to a user, or empty when it is unknown or expired. */
    @Transactional
    public Optional<AuthenticatedUser> authenticate(String rawToken) {
        if (TextUtils.isBlank(rawToken) || rawToken.length() > 200) {
            return Optional.empty();
        }
        Optional<AuthToken> found = tokens.findByTokenHash(hash(rawToken));
        if (found.isEmpty()) {
            return Optional.empty();
        }
        AuthToken token = found.get();
        Instant now = Instant.now();
        if (token.getExpiresAt().isBefore(now)) {
            tokens.delete(token);
            return Optional.empty();
        }
        if (token.getLastUsedAt() == null || token.getLastUsedAt().plus(LAST_USED_UPDATE_INTERVAL).isBefore(now)) {
            token.setLastUsedAt(now);
        }
        AppUser user = token.getUser();
        return Optional.of(new AuthenticatedUser(user.getId(), user.getEmail()));
    }

    public void logout(String rawToken) {
        if (!TextUtils.isBlank(rawToken)) {
            tokens.deleteByTokenHash(hash(rawToken));
        }
    }

    public void logoutEverywhere(Long userId) {
        tokens.deleteAllForUser(userId);
    }

    @Transactional(readOnly = true)
    public UserDto currentUser(Long userId) {
        return UserDto.from(requireUser(userId));
    }

    @Transactional
    public UserDto updateAccount(Long userId, AuthDtos.UpdateAccountRequest request) {
        AppUser user = requireUser(userId);
        user.setDisplayName(InputSanitizer.clean(request.displayName()));
        return UserDto.from(user);
    }

    /** Changes the password, signs out all sessions and returns a fresh token for this device. */
    @Transactional
    public IssuedSession changePassword(Long userId, AuthDtos.ChangePasswordRequest request) {
        AppUser user = requireUser(userId);
        if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throw ApiException.badRequest("INCORRECT_PASSWORD", "Your current password is incorrect.");
        }
        validatePasswordStrength(request.newPassword());
        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        user.setPasswordChangedAt(Instant.now());
        tokens.deleteAllForUser(userId);
        return issueToken(user);
    }

    /** Permanently deletes the account, its profile, scan history and sessions. */
    @Transactional
    public void deleteAccount(Long userId, AuthDtos.DeleteAccountRequest request) {
        AppUser user = requireUser(userId);
        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw ApiException.badRequest("INCORRECT_PASSWORD", "Your password is incorrect.");
        }
        extractions.deleteAllForUser(userId);
        scans.deleteAllForUser(userId);
        profiles.deleteByUserId(userId);
        tokens.deleteAllForUser(userId);
        users.delete(user);
    }

    @Scheduled(fixedDelay = 3_600_000, initialDelay = 60_000)
    public void purgeExpiredTokens() {
        tokens.deleteExpired(Instant.now());
    }

    private IssuedSession issueToken(AppUser user) {
        byte[] bytes = new byte[32];
        secureRandom.nextBytes(bytes);
        String rawToken = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        Instant now = Instant.now();
        AuthToken token = new AuthToken();
        token.setTokenHash(hash(rawToken));
        token.setUser(user);
        token.setCreatedAt(now);
        token.setLastUsedAt(now);
        token.setExpiresAt(now.plus(Duration.ofHours(securityProperties.sessionTtlHours())));
        tokens.save(token);
        return new IssuedSession(rawToken, token.getExpiresAt(), UserDto.from(user));
    }

    private AppUser requireUser(Long userId) {
        return users.findById(userId)
                .orElseThrow(() -> ApiException.unauthorized("Your session is no longer valid. Please sign in again."));
    }

    private static String normalizeEmail(String email) {
        return email == null ? "" : email.strip().toLowerCase(Locale.ROOT);
    }

    private static void validatePasswordStrength(String password) {
        boolean hasLetter = password.chars().anyMatch(Character::isLetter);
        boolean hasDigit = password.chars().anyMatch(Character::isDigit);
        if (password.length() < 8 || !hasLetter || !hasDigit) {
            throw ApiException.badRequest("WEAK_PASSWORD",
                    "Use at least 8 characters, including at least one letter and one number.");
        }
    }

    static String hash(String rawToken) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(rawToken.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }

    private record FailedLogins(int count, Instant windowStart) {
        static FailedLogins recordFailure(FailedLogins existing) {
            Instant now = Instant.now();
            if (existing == null || existing.windowStart.plus(LOGIN_LOCK_WINDOW).isBefore(now)) {
                return new FailedLogins(1, now);
            }
            return new FailedLogins(existing.count + 1, existing.windowStart);
        }

        boolean isLocked() {
            return count >= MAX_FAILED_LOGINS && windowStart.plus(LOGIN_LOCK_WINDOW).isAfter(Instant.now());
        }
    }
}
