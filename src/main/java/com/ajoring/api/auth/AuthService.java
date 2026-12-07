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
import com.ajoring.api.shared.security.AuthProperties;
import com.ajoring.api.shared.security.JwtService;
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
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final LoginRateLimiter rateLimiter;
    private final UserMapper userMapper;
    private final AuthProperties properties;

    /** Pre-computed hash used to equalize timing when the email is unknown. */
    private final String decoyHash;

    public AuthService(UserRepository userRepository,
                       RefreshTokenRepository refreshTokenRepository,
                       PasswordEncoder passwordEncoder,
                       JwtService jwtService,
                       LoginRateLimiter rateLimiter,
                       UserMapper userMapper,
                       AuthProperties properties) {
        this.userRepository = userRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.rateLimiter = rateLimiter;
        this.userMapper = userMapper;
        this.properties = properties;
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
        return userMapper.toResponse(user);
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
