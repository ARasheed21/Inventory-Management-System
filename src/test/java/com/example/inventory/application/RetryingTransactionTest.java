package com.example.inventory.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;

import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.transaction.PlatformTransactionManager;

class RetryingTransactionTest {

    private final RetryingTransaction transaction = new RetryingTransaction(mock(PlatformTransactionManager.class));
    private final AtomicInteger attempts = new AtomicInteger();

    @Test
    void aConflictIsTriedAgain() {
        String result = transaction.execute(() -> {
            if (attempts.incrementAndGet() < 3) {
                throw new OptimisticLockingFailureException("someone was faster");
            }
            return "done";
        });

        assertEquals("done", result);
        assertEquals(3, attempts.get());
    }

    @Test
    void endlessConflictsEndAsAnIllegalState() {
        IllegalStateException error = assertThrows(IllegalStateException.class, () -> transaction.execute(() -> {
            attempts.incrementAndGet();
            throw new OptimisticLockingFailureException("someone was faster");
        }));

        assertEquals("This was changed by someone else at the same time. Please try again.", error.getMessage());
        assertEquals(5, attempts.get());
    }

    @Test
    void otherFailuresAreNotRepeated() {
        assertThrows(IllegalArgumentException.class, () -> transaction.execute(() -> {
            attempts.incrementAndGet();
            throw new IllegalArgumentException("bad request");
        }));

        assertEquals(1, attempts.get());
    }
}
