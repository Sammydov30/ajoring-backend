package com.ajoring.api.auth;

import com.ajoring.api.auth.dto.ChangePasswordRequest;
import com.ajoring.api.auth.dto.LoginRequest;
import com.ajoring.api.auth.dto.RegisterRequest;
import com.ajoring.api.auth.dto.TokenResponse;
import com.ajoring.api.auth.dto.UserResponse;
import com.ajoring.api.shared.error.BusinessException;
import com.ajoring.api.shared.error.ConflictException;
import com.ajoring.api.shared.error.ErrorCode;
import com.ajoring.api.shared.error.NotFoundException;
import com.ajoring.api.shared.event.PasswordResetRequestedEvent;
import com.ajoring.api.shared.event.UserRegisteredEvent;
import com.ajoring.api.shared.security.AuthProperties;
import com.ajoring.api.shared.security.JwtService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.EnumSet;
import java.util.HexFormat;
import java.util.List;

/**
 * Authentication use cases: registration, login (with lockout + rate limit),
 * refresh-token rotation, logout and password change. All business rules and
 * authorization live here; the controller only maps HTTP.
 */
@Service
public class AuthService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordResetTokenRepository passwordResetTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final LoginRateLimiter rateLimiter;
    private final UserMapper userMapper;
    private final ApplicationEventPublisher events;
    private final AuthProperties properties;
    private final GoogleTokenVerifier googleVerifier;

    /** Pre-computed hash used to equalize timing when the email is unknown. */
    private final String decoyHash;

    public AuthService(UserRepository userRepository,
                       RefreshTokenRepository refreshTokenRepository,
                       PasswordResetTokenRepository passwordResetTokenRepository,
                       PasswordEncoder passwordEncoder,
                       JwtService jwtService,
                       LoginRateLimiter rateLimiter,
                       UserMapper userMapper,
                       ApplicationEventPublisher events,
                       AuthProperties properties,
                       GoogleTokenVerifier googleVerifier) {
        this.userRepository = userRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.passwordResetTokenRepository = passwordResetTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.rateLimiter = rateLimiter;
        this.userMapper = userMapper;
        this.events = events;
        this.properties = properties;
        this.googleVerifier = googleVerifier;
        this.decoyHash = passwordEncoder.encode("decoy-password-placeholder");
    }

    @Transactional
    public UserResponse register(RegisterRequest request) {
        String email = normalizeEmail(request.email());
        if (userRepository.existsByEmail(email)) {
            throw new ConflictException("An account with this email already exists");
        }
        User user = User.create(
                email,
                emptyToNull(request.phone()),
                passwordEncoder.encode(request.password()),
                EnumSet.of(Role.MEMBER));
        userRepository.save(user);
        events.publishEvent(new UserRegisteredEvent(user.getId(), user.getEmail(), user.getPhone()));
        return userMapper.toResponse(user);
    }

    /**
     * Sign in (or sign up) with a verified Google ID token. A first-time Google
     * email creates a MEMBER account with an unusable random password - the user
     * signs in through Google, never with a password, unless they later set one
     * via password reset. An existing account is matched by email, linking the
     * two logins. Issues our own token pair exactly as a password login does.
     */
    @Transactional
    public TokenResponse googleSignIn(String idToken) {
        GoogleTokenVerifier.GoogleIdentity identity = googleVerifier.verify(idToken);
        if (!identity.emailVerified()) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR,
                    "Your Google email address is not verified");
        }
        String email = normalizeEmail(identity.email());
        OffsetDateTime now = OffsetDateTime.now();

        User user = userRepository.findByEmail(email).orElseGet(() -> {
            User created = User.create(
                    email, null, passwordEncoder.encode(generateOpaqueToken()), EnumSet.of(Role.MEMBER));
            userRepository.save(created);
            events.publishEvent(new UserRegisteredEvent(created.getId(), created.getEmail(), created.getPhone()));
            return created;
        });

        if (user.getStatus() == UserStatus.DISABLED) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "This account has been disabled");
        }
        if (user.isLocked(now)) {
            throw new BusinessException(ErrorCode.TOO_MANY_REQUESTS,
                    "This account is temporarily locked. Please try again later.");
        }
        user.recordSuccessfulLogin();
        return issueTokens(user, now);
    }

    /**
     * Starts a password reset. Always succeeds from the caller's point of view -
     * whether or not the email is registered - so the endpoint cannot be used to
     * discover which addresses have accounts. When the email is known, any prior
     * tokens are invalidated and a fresh single-use token is e-mailed.
     */
    @Transactional
    public void requestPasswordReset(String email) {
        User user = userRepository.findByEmail(normalizeEmail(email)).orElse(null);
        if (user == null || user.getStatus() == UserStatus.DISABLED) {
            return;
        }
        OffsetDateTime now = OffsetDateTime.now();
        passwordResetTokenRepository.invalidateAllForUser(user.getId(), now);

        String rawToken = generateOpaqueToken();
        passwordResetTokenRepository.save(PasswordResetToken.issue(
                user.getId(), sha256(rawToken), now.plus(properties.passwordResetTokenTtl())));

        events.publishEvent(new PasswordResetRequestedEvent(user.getId(), user.getEmail(), rawToken));
    }

    /** Completes a password reset: validates the token, sets the new password and revokes all sessions. */
    @Transactional
    public void confirmPasswordReset(String rawToken, String newPassword) {
        OffsetDateTime now = OffsetDateTime.now();
        PasswordResetToken token = passwordResetTokenRepository.findByTokenHash(sha256(rawToken))
                .filter(t -> t.isUsable(now))
                .orElseThrow(() -> new BusinessException(ErrorCode.VALIDATION_ERROR,
                        "This reset link is invalid or has expired"));

        User user = userRepository.findById(token.getUserId())
                .orElseThrow(() -> new NotFoundException("User not found"));
        user.changePassword(passwordEncoder.encode(newPassword));
        token.markUsed();
        refreshTokenRepository.revokeAllForUser(user.getId(), now); // log out every session
    }

    /**
     * {@code noRollbackFor} keeps the failed-attempt counter persisted even
     * though we throw: the lockout state must survive a rejected login.
     */
    @Transactional(noRollbackFor = BusinessException.class)
    public TokenResponse login(LoginRequest request, String clientIp) {
        if (!rateLimiter.tryAcquire(clientIp)) {
            throw new BusinessException(ErrorCode.TOO_MANY_REQUESTS,
                    "Too many login attempts. Please wait a minute and try again");
        }

        OffsetDateTime now = OffsetDateTime.now();
        User user = userRepository.findByEmail(normalizeEmail(request.email())).orElse(null);

        if (user == null) {
            passwordEncoder.matches(request.password(), decoyHash); // constant-time decoy
            throw invalidCredentials();
        }
        if (user.isLocked(now) || user.getStatus() == UserStatus.DISABLED) {
            throw invalidCredentials();
        }
        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            user.recordFailedLogin(properties.maxFailedAttempts(), now.plus(properties.lockDuration()));
            throw invalidCredentials();
        }

        user.recordSuccessfulLogin();
        return issueTokens(user, now);
    }

    @Transactional
    public TokenResponse refresh(String rawRefreshToken) {
        OffsetDateTime now = OffsetDateTime.now();
        RefreshToken token = refreshTokenRepository.findByTokenHash(sha256(rawRefreshToken))
                .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHENTICATED, "Invalid refresh token"));
        if (!token.isActive(now)) {
            throw new BusinessException(ErrorCode.UNAUTHENTICATED, "Invalid refresh token");
        }
        token.revoke(); // rotation: the old token is spent
        User user = userRepository.findWithRolesById(token.getUser().getId())
                .orElseThrow(() -> new NotFoundException("User not found"));
        return issueTokens(user, now);
    }

    @Transactional
    public void logout(String rawRefreshToken) {
        refreshTokenRepository.findByTokenHash(sha256(rawRefreshToken)).ifPresent(RefreshToken::revoke);
    }

    @Transactional(readOnly = true)
    public UserResponse me(Long userId) {
        User user = userRepository.findWithRolesById(userId)
                .orElseThrow(() -> new NotFoundException("User not found"));
        return userMapper.toResponse(user);
    }

    @Transactional
    public void changePassword(Long userId, ChangePasswordRequest request) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new NotFoundException("User not found"));
        if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "Current password is incorrect");
        }
        user.changePassword(passwordEncoder.encode(request.newPassword()));
        refreshTokenRepository.revokeAllForUser(userId, OffsetDateTime.now()); // log out other sessions
    }

    // --- helpers ---

    private TokenResponse issueTokens(User user, OffsetDateTime now) {
        List<String> roles = user.getRoles().stream().map(Role::name).toList();
        String accessToken = jwtService.generateAccessToken(user.getId(), user.getEmail(), roles);

        String rawRefreshToken = generateOpaqueToken();
        RefreshToken refreshToken = RefreshToken.issue(
                user, sha256(rawRefreshToken), now.plus(properties.refreshTokenTtl()));
        refreshTokenRepository.save(refreshToken);

        return TokenResponse.bearer(accessToken, jwtService.accessTtlSeconds(), rawRefreshToken);
    }

    private static BusinessException invalidCredentials() {
        return new BusinessException(ErrorCode.UNAUTHENTICATED, "Invalid email or password");
    }

    private static String normalizeEmail(String email) {
        return email.trim().toLowerCase();
    }

    private static String emptyToNull(String value) {
        return (value == null || value.isBlank()) ? null : value;
    }

    private static String generateOpaqueToken() {
        byte[] bytes = new byte[32];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }
}
