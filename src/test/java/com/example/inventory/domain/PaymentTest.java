package com.example.inventory.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.example.inventory.domain.entities.Payment;
import com.example.inventory.domain.entities.Payment.Status;
import com.example.inventory.domain.valueobjects.Money;

class PaymentTest {

    private static final Instant START = Instant.parse("2026-12-29T12:00:00Z");

    private final Payment payment = Payment.start("p-1", "order-1", "paymob-1", Money.of("20.00", "EGP"), START);

    @Test
    void isCheckedForTheFirstTimeAfterAMinute() {
        assertThat(payment.getStatus()).isEqualTo(Status.STARTED);
        assertThat(payment.getNextCheckAt()).isEqualTo(START.plus(Duration.ofMinutes(1)));
    }

    /** Every minute while the units can still be reserved, then less and less often. */
    @ParameterizedTest
    @CsvSource({ "PT1M, PT1M", "PT19M59S, PT1M", "PT20M, PT10M", "PT1H59M, PT10M", "PT2H, PT1H", "PT23H59M, PT1H" })
    void isCheckedLessOftenTheOlderItGets(Duration age, Duration pause) {
        Instant now = START.plus(age);

        payment.checked(now);

        assertThat(payment.getStatus()).isEqualTo(Status.STARTED);
        assertThat(payment.getNextCheckAt()).isEqualTo(now.plus(pause));
    }

    @Test
    void isGivenUpAfterADay() {
        payment.checked(START.plus(Duration.ofHours(24)));

        assertThat(payment.getStatus()).isEqualTo(Status.ABANDONED);
    }

    @Test
    void aCheckDoesNotUndoASuccess() {
        payment.succeed();

        payment.checked(START.plus(Duration.ofHours(24)));

        assertThat(payment.getStatus()).isEqualTo(Status.SUCCEEDED);
    }

    @Test
    void moneyCanStillArriveAfterItWasGivenUp() {
        payment.checked(START.plus(Duration.ofHours(24)));

        payment.succeed();

        assertThat(payment.getStatus()).isEqualTo(Status.SUCCEEDED);
    }
}
