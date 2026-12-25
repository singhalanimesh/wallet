package com.example.wallet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verifyNoInteractions;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;

import com.example.wallet.exceptions.IdempotencyConflictException;
import com.example.wallet.exceptions.IdempotencyKeyReusedException;
import com.example.wallet.exceptions.InsufficientFundsException;
import com.example.wallet.response.StoredResponse;

public class IdempotencyServiceTest {

    @Test
    public void newKeyRunsActionAndStoresResponse() {
        IdempotencyRepository repository = mock(IdempotencyRepository.class);
        IdempotencyService service = new IdempotencyService(repository);
        when(repository.findByOwnerIdAndIdempotencyKey("owner", "key-1")).thenReturn(Optional.empty());

        StoredResponse result = service.execute("owner", "key-1", "hash-1",
                () -> new StoredResponse(201, "{\"id\":1}"));

        assertEquals(201, result.status());
        assertEquals("{\"id\":1}", result.body());

        ArgumentCaptor<IdempotencyRecord> captor = ArgumentCaptor.forClass(IdempotencyRecord.class);
        verify(repository).saveAndFlush(captor.capture());
        assertEquals("owner", captor.getValue().getOwnerId());
        assertEquals("key-1", captor.getValue().getIdempotencyKey());
        assertEquals("hash-1", captor.getValue().getRequestHash());
        assertEquals(201, captor.getValue().getResponseStatus());
        assertEquals("{\"id\":1}", captor.getValue().getResponseBody());
    }

    @Test
    public void sameKeyAndRequestReturnsStoredResponseWithoutRunningAction() {
        IdempotencyRepository repository = mock(IdempotencyRepository.class);
        IdempotencyService service = new IdempotencyService(repository);
        IdempotencyRecord stored = new IdempotencyRecord("owner", "key-1", "hash-1", 201, "{\"id\":1}");
        when(repository.findByOwnerIdAndIdempotencyKey("owner", "key-1")).thenReturn(Optional.of(stored));
        AtomicInteger calls = new AtomicInteger();

        StoredResponse result = service.execute("owner", "key-1", "hash-1", () -> {
            calls.incrementAndGet();
            return new StoredResponse(201, "something else");
        });

        assertEquals(0, calls.get());
        assertEquals(201, result.status());
        assertEquals("{\"id\":1}", result.body());
        verify(repository, never()).saveAndFlush(any(IdempotencyRecord.class));
    }

    @Test
    public void sameKeyWithDifferentRequestThrowsWithoutRunningAction() {
        IdempotencyRepository repository = mock(IdempotencyRepository.class);
        IdempotencyService service = new IdempotencyService(repository);
        IdempotencyRecord stored = new IdempotencyRecord("owner", "key-1", "hash-1", 201, "{\"id\":1}");
        when(repository.findByOwnerIdAndIdempotencyKey("owner", "key-1")).thenReturn(Optional.of(stored));
        AtomicInteger calls = new AtomicInteger();

        assertThrows(IdempotencyKeyReusedException.class, () -> service.execute("owner", "key-1", "hash-2", () -> {
            calls.incrementAndGet();
            return new StoredResponse(201, "{}");
        }));

        assertEquals(0, calls.get());
        verify(repository, never()).saveAndFlush(any(IdempotencyRecord.class));
    }

    @Test
    public void failedActionIsNotStored() {
        IdempotencyRepository repository = mock(IdempotencyRepository.class);
        IdempotencyService service = new IdempotencyService(repository);
        when(repository.findByOwnerIdAndIdempotencyKey("owner", "key-1")).thenReturn(Optional.empty());

        assertThrows(InsufficientFundsException.class, () -> service.execute("owner", "key-1", "hash-1", () -> {
            throw new InsufficientFundsException();
        }));

        verify(repository, never()).saveAndFlush(any(IdempotencyRecord.class));
    }

    @Test
    public void duplicateInsertBecomesConflictException() {
        IdempotencyRepository repository = mock(IdempotencyRepository.class);
        IdempotencyService service = new IdempotencyService(repository);
        when(repository.findByOwnerIdAndIdempotencyKey("owner", "key-1")).thenReturn(Optional.empty());
        when(repository.saveAndFlush(any(IdempotencyRecord.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate key"));

        assertThrows(IdempotencyConflictException.class,
                () -> service.execute("owner", "key-1", "hash-1", () -> new StoredResponse(201, "{}")));
    }

    @Test
    public void hashIsStableAndDistinguishesInputs() {
        assertEquals("ca978112ca1bbdcafac231b39a23dc4da786eff8147c4e72b9807785afee48bb",
                IdempotencyService.hash("a"));
        assertEquals(IdempotencyService.hash("DEPOSIT|9|100"), IdempotencyService.hash("DEPOSIT|9|100"));
        assertNotEquals(IdempotencyService.hash("DEPOSIT|9|100"), IdempotencyService.hash("DEPOSIT|9|101"));
        assertEquals(64, IdempotencyService.hash("anything").length());
    }

    @Test
    public void blankKeyIsRejectedBeforeAnyWork() {
        IdempotencyRepository repository = mock(IdempotencyRepository.class);
        IdempotencyService service = new IdempotencyService(repository);
        AtomicInteger calls = new AtomicInteger();

        assertThrows(IllegalArgumentException.class, () -> service.execute("owner", "", "hash-1", () -> {
            calls.incrementAndGet();
            return new StoredResponse(201, "{}");
        }));
        assertThrows(IllegalArgumentException.class, () -> service.execute("owner", "   ", "hash-1", () -> {
            calls.incrementAndGet();
            return new StoredResponse(201, "{}");
        }));

        assertEquals(0, calls.get());
        verifyNoInteractions(repository);
    }

    @Test
    public void tooLongKeyIsRejectedBeforeAnyWork() {
        IdempotencyRepository repository = mock(IdempotencyRepository.class);
        IdempotencyService service = new IdempotencyService(repository);
        AtomicInteger calls = new AtomicInteger();
        String tooLong = "k".repeat(101);

        assertThrows(IllegalArgumentException.class, () -> service.execute("owner", tooLong, "hash-1", () -> {
            calls.incrementAndGet();
            return new StoredResponse(201, "{}");
        }));

        assertEquals(0, calls.get());
        verifyNoInteractions(repository);
    }

    @Test
    public void keyOfExactlyOneHundredCharactersIsAccepted() {
        IdempotencyRepository repository = mock(IdempotencyRepository.class);
        IdempotencyService service = new IdempotencyService(repository);
        String maxKey = "k".repeat(100);
        when(repository.findByOwnerIdAndIdempotencyKey("owner", maxKey)).thenReturn(Optional.empty());

        StoredResponse result = service.execute("owner", maxKey, "hash-1", () -> new StoredResponse(201, "{}"));

        assertEquals(201, result.status());
    }
}