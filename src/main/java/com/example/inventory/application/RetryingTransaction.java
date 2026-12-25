package com.example.inventory.application;

import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Supplier;

import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Runs work in one transaction, and again from the start when someone else changed the same rows first.
 * The work must read everything it needs itself, so that each attempt sees the current state.
 */
@Component
public class RetryingTransaction {

    private static final int MAX_ATTEMPTS = 5;

    private final TransactionTemplate transactionTemplate;

    public RetryingTransaction(PlatformTransactionManager transactionManager) {
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    public <T> T execute(Supplier<T> work) {
        for (int attempt = 1;; attempt++) {
            try {
                return transactionTemplate.execute(status -> work.get());
            } catch (ConcurrencyFailureException ex) {
                if (attempt == MAX_ATTEMPTS) {
                    throw new IllegalStateException(
                            "This was changed by someone else at the same time. Please try again.", ex);
                }
                pause(attempt);
            }
        }
    }

    /** A short random wait, so that competing requests do not collide again in step. */
    private static void pause(int attempt) {
        LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(ThreadLocalRandom.current().nextLong(1, 20L * attempt)));
    }
}
