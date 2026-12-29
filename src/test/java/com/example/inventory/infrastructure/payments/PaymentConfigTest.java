package com.example.inventory.infrastructure.payments;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.example.inventory.application.ports.PaymentGateway;

class PaymentConfigTest {

    private static final String[] ALL = { "payments.paymob.base-url=https://accept.paymob.com",
            "payments.paymob.secret-key=sk", "payments.paymob.public-key=pk", "payments.paymob.api-key=ak",
            "payments.paymob.hmac-secret=hs", "payments.paymob.card-integration-id=1",
            "payments.paymob.wallet-integration-id=2",
            "payments.paymob.callback-url=https://shop.example/api/payments/paymob/callback" };

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(PaymentConfig.class);

    @Test
    void simulatesPaymentsOnADevelopmentMachineWithoutKeys() {
        runner.withPropertyValues("spring.profiles.active=dev").run(context -> assertThat(
                context.getBean(PaymentGateway.class).takesRealPayments()).isFalse());
    }

    @ParameterizedTest
    @ValueSource(strings = { "", "prod", "dev,prod" })
    void aRealServerDoesNotStartWithoutKeys(String profiles) {
        runner.withPropertyValues("spring.profiles.active=" + profiles)
                .run(context -> assertThat(context).hasFailed());
    }

    @ParameterizedTest
    @ValueSource(strings = { "dev", "prod" })
    void usesPaymobWithAllKeys(String profile) {
        runner.withPropertyValues(ALL).withPropertyValues("spring.profiles.active=" + profile)
                .run(context -> assertThat(context.getBean(PaymentGateway.class).takesRealPayments()).isTrue());
    }

    /** Otherwise a typing mistake would quietly bring back the simulated payments. */
    @Test
    void aMissingSettingStopsTheStartAndIsNamed() {
        runner.withPropertyValues(ALL)
                .withPropertyValues("spring.profiles.active=dev", "payments.paymob.hmac-secret=")
                .run(context -> assertThat(context.getStartupFailure()).rootCause()
                        .hasMessageContaining("PAYMOB_HMAC_SECRET").hasMessageNotContaining("PAYMOB_API_KEY"));
    }

    @Test
    void walletsAreOptional() {
        runner.withPropertyValues(ALL)
                .withPropertyValues("spring.profiles.active=prod", "payments.paymob.wallet-integration-id=")
                .run(context -> assertThat(context.getBean(PaymentGateway.class).takesRealPayments()).isTrue());
    }

    @Test
    void aWalletAloneIsNotEnough() {
        runner.withPropertyValues("spring.profiles.active=dev", "payments.paymob.wallet-integration-id=2")
                .run(context -> assertThat(context).hasFailed());
    }

    @ParameterizedTest
    @ValueSource(strings = { "card-integration-id=card", "wallet-integration-id=wallet", "callback-url=http://shop.example/callback" })
    void aSettingThatCannotWorkStopsTheStart(String setting) {
        runner.withPropertyValues(ALL)
                .withPropertyValues("spring.profiles.active=dev", "payments.paymob." + setting)
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void theSettingsDoNotShowTheirKeys() {
        assertThat(PaymobCallbacksTest.settings("very-secret").toString()).doesNotContain("secret", "key");
    }
}
