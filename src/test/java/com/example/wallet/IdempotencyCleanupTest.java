package com.example.wallet;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

public class IdempotencyCleanupTest {

    @Test
    public void deleteExpiredKeysUsesCutoffOfSixHoursAgo() {
        IdempotencyRepository repository = mock(IdempotencyRepository.class);
        IdempotencyCleanup cleanup = new IdempotencyCleanup(repository);

        Instant before = Instant.now().minus(Duration.ofHours(6));
        cleanup.deleteExpiredKeys();
        Instant after = Instant.now().minus(Duration.ofHours(6));

        ArgumentCaptor<Instant> captor = ArgumentCaptor.forClass(Instant.class);
        verify(repository).deleteOlderThan(captor.capture());
        assertFalse(captor.getValue().isBefore(before));
        assertFalse(captor.getValue().isAfter(after));
    }
}
