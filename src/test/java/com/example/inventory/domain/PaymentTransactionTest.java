package com.example.inventory.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.example.inventory.domain.valueobjects.Money;
import com.example.inventory.domain.valueobjects.PaymentTransaction;
import com.example.inventory.domain.valueobjects.PaymentTransaction.RefundStatus;

class PaymentTransactionTest {

    private static final Instant NOW = Instant.parse("2026-12-29T12:00:00Z");

    @Test
    void moneyThatPaidForAnOrderIsNotRefunded() {
        PaymentTransaction transaction = PaymentTransaction.record("5", "p-1", true, Money.of("20.00", "EGP"), false,
                NOW);

        assertThat(transaction.refundStatus()).isEqualTo(RefundStatus.NONE);
        assertThat(transaction.nextRefundCheckAt()).isNull();
        assertThat(transaction.refundRequested(NOW)).isEqualTo(transaction);
        assertThat(transaction.refundNotSeen(NOW)).isEqualTo(transaction);
    }

    @Test
    void moneyThatPaidForNothingIsRefundedAtOnce() {
        assertThat(due().refundStatus()).isEqualTo(RefundStatus.DUE);
        assertThat(due().nextRefundCheckAt()).isEqualTo(NOW);
    }

    @Test
    void aRequestedRefundIsCheckedAfterAMinute() {
        PaymentTransaction requested = due().refundRequested(NOW);

        assertThat(requested.refundStatus()).isEqualTo(RefundStatus.REQUESTED);
        assertThat(requested.nextRefundCheckAt()).isEqualTo(NOW.plusSeconds(60));
    }

    /** Only a refund that was clearly refused may be asked for again. */
    @Test
    void onlyARefusedRefundIsDueAgain() {
        PaymentTransaction requested = due().refundRequested(NOW);

        assertThat(requested.refundNotSeen(NOW).refundStatus()).isEqualTo(RefundStatus.REQUESTED);
        assertThat(requested.refundRefused(NOW).refundStatus()).isEqualTo(RefundStatus.DUE);
        assertThat(requested.refunded().refundRefused(NOW).refundStatus()).isEqualTo(RefundStatus.REFUNDED);
    }

    @ParameterizedTest
    @CsvSource({ "0, PT1M", "9, PT1M", "10, PT10M", "21, PT10M", "22, PT1H", "42, PT1H" })
    void isCheckedLessAndLessOften(int checksBefore, Duration pause) {
        PaymentTransaction checked = afterChecks(checksBefore).refundNotSeen(NOW);

        assertThat(checked.refundStatus()).isEqualTo(RefundStatus.REQUESTED);
        assertThat(checked.nextRefundCheckAt()).isEqualTo(NOW.plus(pause));
    }

    /** Somebody has to look at it then. A refund by hand is still noticed. */
    @Test
    void afterADayItIsStuckAndLookedUpDaily() {
        PaymentTransaction stuck = afterChecks(43).refundNotSeen(NOW);

        assertThat(stuck.refundStatus()).isEqualTo(RefundStatus.STUCK);
        assertThat(stuck.nextRefundCheckAt()).isEqualTo(NOW.plus(Duration.ofDays(1)));
        assertThat(stuck.refundNotSeen(NOW).refundStatus()).isEqualTo(RefundStatus.STUCK);
        assertThat(stuck.refundRequested(NOW)).isEqualTo(stuck);
        assertThat(stuck.refunded().refundStatus()).isEqualTo(RefundStatus.REFUNDED);
    }

    @Test
    void aRefundThatIsRefusedForADayIsStuckToo() {
        assertThat(afterChecks(43).refundRefused(NOW).refundStatus()).isEqualTo(RefundStatus.STUCK);
    }

    @Test
    void withoutAnAnswerFromPaymobOnlyTimePasses() {
        PaymentTransaction postponed = due().refundCheckPostponed(NOW);

        assertThat(postponed.refundStatus()).isEqualTo(RefundStatus.DUE);
        assertThat(postponed.refundChecks()).isZero();
        assertThat(postponed.nextRefundCheckAt()).isEqualTo(NOW.plusSeconds(60));
    }

    @Test
    void aFinishedRefundStaysFinished() {
        PaymentTransaction refunded = due().refunded();

        assertThat(refunded.nextRefundCheckAt()).isNull();
        assertThat(refunded.refundNotSeen(NOW)).isEqualTo(refunded);
        assertThat(refunded.refundCheckPostponed(NOW)).isEqualTo(refunded);
    }

    private static PaymentTransaction due() {
        return PaymentTransaction.record("5", "p-1", true, Money.of("20.00", "EGP"), true, NOW);
    }

    private static PaymentTransaction afterChecks(int checks) {
        PaymentTransaction transaction = due().refundRequested(NOW);
        for (int i = 0; i < checks; i++) {
            transaction = transaction.refundNotSeen(NOW);
        }
        return transaction;
    }
}
