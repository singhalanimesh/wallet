package com.example.wallet;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Optional;
import java.util.function.Supplier;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.wallet.exceptions.IdempotencyConflictException;
import com.example.wallet.exceptions.IdempotencyKeyReusedException;
import com.example.wallet.response.StoredResponse;

@Service
public class IdempotencyService {

    private final IdempotencyRepository idempotencyRepository;

    public IdempotencyService(IdempotencyRepository idempotencyRepository) {
        this.idempotencyRepository = idempotencyRepository;
    }

    @Transactional
    public StoredResponse execute(String ownerId, String key, String requestHash, Supplier<StoredResponse> action) {
        if (key == null || key.isBlank() || key.length() > 100) {
            throw new IllegalArgumentException("Idempotency-Key must be between 1 and 100 characters");
        }
        Optional<IdempotencyRecord> existing = idempotencyRepository.findByOwnerIdAndIdempotencyKey(ownerId, key);

        if (existing.isPresent()) {
            IdempotencyRecord record = existing.get();
            if (!record.getRequestHash().equals(requestHash)) {
                throw new IdempotencyKeyReusedException();
            }
            return new StoredResponse(record.getResponseStatus(), record.getResponseBody());
        }

        StoredResponse response = action.get();
        try {
            idempotencyRepository.saveAndFlush(new IdempotencyRecord(
                    ownerId, key, requestHash, response.status(), response.body()));
        } catch (DataIntegrityViolationException e) {
            throw new IdempotencyConflictException();
        }
        return response;
    }

    public static String hash(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(bytes);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }
}