package com.ajoring.api.idempotency;

import com.ajoring.api.shared.error.BusinessException;
import com.ajoring.api.shared.error.ConflictException;
import com.ajoring.api.shared.error.ErrorCode;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.function.Supplier;

/**
 * Makes a money-moving request safe to retry. A request carrying an
 * {@code Idempotency-Key} runs once; the response is stored against
 * {@code (user, key)} and replayed on any later request with the same key, so a
 * client that retries after a timeout never moves money twice.
 *
 * <p>The stored record and the work it describes are written in the <em>same</em>
 * transaction. The UNIQUE {@code (user_id, idem_key)} constraint therefore lets a
 * key commit exactly once: if two requests with one key race, only one insert
 * can commit — the other fails and its ledger write rolls back with it.
 */
@Service
public class IdempotencyService {

    private static final int MAX_KEY_LENGTH = 120;

    private final IdempotencyRepository repo;
    private final ObjectMapper mapper;

    public IdempotencyService(IdempotencyRepository repo, ObjectMapper mapper) {
        this.repo = repo;
        this.mapper = mapper;
    }

    /**
     * Run {@code action} at most once per {@code (userId, key)}. With no key the
     * action simply runs (no idempotency). With a key: a matching stored response
     * is replayed; the same key with a different request body is a conflict.
     *
     * @param scope         endpoint identity (e.g. {@code "transfer:42"}), part of the fingerprint
     * @param request       the request body, fingerprinted so key reuse with a different body is caught
     * @param successStatus the HTTP status stored for the cached response
     */
    @Transactional
    public <T> T execute(Long userId, String key, String scope, Object request,
                         int successStatus, Supplier<T> action, Class<T> type) {
        if (key == null || key.isBlank()) {
            return action.get();
        }
        if (key.length() > MAX_KEY_LENGTH) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR,
                    "Idempotency-Key must be at most " + MAX_KEY_LENGTH + " characters");
        }

        String fingerprint = fingerprint(scope, request);

        var existing = repo.findByUserIdAndKey(userId, key);
        if (existing.isPresent()) {
            IdempotencyRecord record = existing.get();
            if (!record.getFingerprint().equals(fingerprint)) {
                throw new ConflictException("Idempotency-Key was already used with a different request");
            }
            return deserialize(record.getResponseBody(), type);
        }

        T result = action.get();

        try {
            repo.saveAndFlush(
                    IdempotencyRecord.of(userId, key, scope, fingerprint, successStatus, serialize(result)));
        } catch (DataIntegrityViolationException raced) {
            // A concurrent request with the same key committed first; this one's
            // ledger write rolls back together with the failed insert. The client
            // should retry and will then receive the stored response.
            throw new ConflictException("A request with this Idempotency-Key is already in progress; please retry");
        }
        return result;
    }

    private String fingerprint(String scope, Object request) {
        try {
            String payload = scope + ":" + mapper.writeValueAsString(request);
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (JsonProcessingException | NoSuchAlgorithmException e) {
            throw new IllegalStateException("Could not fingerprint idempotent request", e);
        }
    }

    private String serialize(Object value) {
        try {
            return mapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not serialize idempotent response", e);
        }
    }

    private <T> T deserialize(String json, Class<T> type) {
        try {
            return mapper.readValue(json, type);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not read stored idempotent response", e);
        }
    }
}
