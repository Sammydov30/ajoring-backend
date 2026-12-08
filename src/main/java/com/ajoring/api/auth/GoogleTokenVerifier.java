package com.ajoring.api.auth;

import com.ajoring.api.shared.error.BusinessException;
import com.ajoring.api.shared.error.ErrorCode;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Header;
import io.jsonwebtoken.Jws;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Locator;
import io.jsonwebtoken.ProtectedHeader;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.math.BigInteger;
import java.security.Key;
import java.security.KeyFactory;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.RSAPublicKeySpec;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Verifies Google ID tokens (the credential a Google sign-in button yields)
 * without any heavyweight Google client: it fetches Google's JWKS, verifies the
 * RS256 signature with the key named by the token's {@code kid}, and enforces
 * issuer, audience (our configured client id) and expiry. Google's signing keys
 * are cached and refreshed on an unknown {@code kid} (key rotation) or when the
 * cache goes stale. Returns the verified identity; throws a 401 on any failure.
 */
@Component
public class GoogleTokenVerifier {

    private static final Set<String> ISSUERS = Set.of("accounts.google.com", "https://accounts.google.com");
    private static final Duration CACHE_TTL = Duration.ofHours(1);

    private final GoogleProperties properties;
    private final RestClient http = RestClient.create();
    private final ObjectMapper mapper = new ObjectMapper();

    private final Map<String, RSAPublicKey> keys = new ConcurrentHashMap<>();
    private volatile Instant keysFetchedAt = Instant.EPOCH;

    public GoogleTokenVerifier(GoogleProperties properties) {
        this.properties = properties;
    }

    public record GoogleIdentity(String email, boolean emailVerified, String subject, String name) {
    }

    /** Verify a Google ID token and return the identity it asserts. */
    public GoogleIdentity verify(String idToken) {
        if (!properties.configured()) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "Google sign-in is not enabled");
        }
        try {
            Jws<Claims> jws = Jwts.parser()
                    .keyLocator(keyLocator())
                    .requireAudience(properties.clientId())
                    .build()
                    .parseSignedClaims(idToken);

            Claims claims = jws.getPayload();
            if (!ISSUERS.contains(claims.getIssuer())) {
                throw unauthenticated();
            }
            String email = claims.get("email", String.class);
            if (email == null || email.isBlank()) {
                throw unauthenticated();
            }
            boolean emailVerified = Boolean.TRUE.equals(claims.get("email_verified", Boolean.class));
            return new GoogleIdentity(email, emailVerified, claims.getSubject(), claims.get("name", String.class));
        } catch (JwtException e) {
            throw unauthenticated();
        }
    }

    private Locator<Key> keyLocator() {
        return new Locator<>() {
            @Override
            public Key locate(Header header) {
                String kid = (header instanceof ProtectedHeader protectedHeader)
                        ? protectedHeader.getKeyId() : null;
                if (kid == null) {
                    throw unauthenticated();
                }
                RSAPublicKey key = resolveKey(kid);
                if (key == null) {
                    throw unauthenticated();
                }
                return key;
            }
        };
    }

    private RSAPublicKey resolveKey(String kid) {
        RSAPublicKey cached = keys.get(kid);
        if (cached != null && !stale()) {
            return cached;
        }
        refreshKeys();
        return keys.get(kid);
    }

    private boolean stale() {
        return Instant.now().isAfter(keysFetchedAt.plus(CACHE_TTL));
    }

    private synchronized void refreshKeys() {
        // A concurrent caller may have refreshed while we waited on the lock.
        if (!keys.isEmpty() && !stale()) {
            return;
        }
        try {
            String body = http.get().uri(properties.certsUrl()).retrieve().body(String.class);
            JsonNode jwks = mapper.readTree(body);
            Map<String, RSAPublicKey> parsed = new ConcurrentHashMap<>();
            for (JsonNode jwk : jwks.path("keys")) {
                if (!"RSA".equals(jwk.path("kty").asText())) {
                    continue;
                }
                String kid = jwk.path("kid").asText();
                BigInteger modulus = new BigInteger(1, Base64.getUrlDecoder().decode(jwk.path("n").asText()));
                BigInteger exponent = new BigInteger(1, Base64.getUrlDecoder().decode(jwk.path("e").asText()));
                RSAPublicKey key = (RSAPublicKey) KeyFactory.getInstance("RSA")
                        .generatePublic(new RSAPublicKeySpec(modulus, exponent));
                parsed.put(kid, key);
            }
            if (!parsed.isEmpty()) {
                keys.clear();
                keys.putAll(parsed);
                keysFetchedAt = Instant.now();
            }
        } catch (Exception e) {
            throw unauthenticated();
        }
    }

    private static BusinessException unauthenticated() {
        return new BusinessException(ErrorCode.UNAUTHENTICATED, "Could not verify your Google sign-in");
    }
}
