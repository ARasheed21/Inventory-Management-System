package com.example.inventory.infrastructure.payments;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URI;
import java.time.Instant;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.example.inventory.application.PaymentUnavailableException;
import com.example.inventory.application.ports.PaymentGateway.PaymentRequest;
import com.example.inventory.application.ports.PaymentGateway.StartedPayment;
import com.example.inventory.domain.valueobjects.Address;
import com.example.inventory.domain.valueobjects.Money;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

class PaymobPaymentGatewayTest {

    private static final Address HOME = new Address("Tahrir 1", "Cairo", null, null, "EG", "Mona Ali Hassan",
            "+201001234567");

    private final FakePaymob paymob = new FakePaymob();
    private final PaymobPaymentGateway gateway = new PaymobPaymentGateway(new PaymobSettings(
            URI.create(paymob.address()), "the-secret-key", "the-public-key", "the-api-key", "the-hmac-secret",
            "111", "222", "https://shop.example/api/payments/paymob/callback"));

    @AfterEach
    void stopPaymob() {
        paymob.stop();
    }

    @Test
    void asksPaymobForAPaymentOverTheAmountOfTheOrder() throws Exception {
        StartedPayment started = gateway.start(request("20.50", "EGP", HOME));

        assertThat(started).isEqualTo(new StartedPayment("PAYMOB", paymob.lastOrderId, "the-public-key",
                "the-client-secret"));
        FakePaymob.Request sent = paymob.requests.getFirst();
        assertThat(sent.authorization()).isEqualTo("Token the-secret-key");
        assertThat(sent.body().get("amount").asLong()).isEqualTo(2050);
        assertThat(sent.body().get("currency").asText()).isEqualTo("EGP");
        assertThat(sent.body().get("payment_methods")).isEqualTo(json("[111,222]"));
        assertThat(sent.body().get("special_reference").asText()).isEqualTo("inv-p-1");
        assertThat(sent.body().get("notification_url").asText())
                .isEqualTo("https://shop.example/api/payments/paymob/callback");
        // The checkout in the app closes only when it sees this page
        assertThat(sent.body().get("redirection_url").asText())
                .isEqualTo(paymob.address() + "/api/acceptance/post_pay");
        assertThat(sent.body().get("expiration").asLong()).isBetween(280L, 300L);
        assertThat(sent.body().get("billing_data")).isEqualTo(json("""
                {"first_name":"Mona","last_name":"Ali Hassan","phone_number":"+201001234567","email":"mona@example.com",
                 "street":"Tahrir 1","city":"Cairo","state":"NA","country":"EGY"}"""));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = { "", " " })
    void withoutAWalletOnlyCardsAreOffered(String wallet) throws Exception {
        new PaymobPaymentGateway(new PaymobSettings(URI.create(paymob.address()), "sk", "pk", "ak", "hs", "111",
                wallet, "https://shop.example/api/payments/paymob/callback")).start(request("20.00", "EGP", HOME));

        assertThat(paymob.requests.getFirst().body().get("payment_methods")).isEqualTo(json("[111]"));
    }

    @ParameterizedTest
    @CsvSource({ "20.00, USD", "0.00, EGP", "0.005, EGP" })
    void refusesAnAmountThatCannotBePaid(String amount, String currency) {
        assertThatThrownBy(() -> gateway.start(request(amount, currency, HOME)))
                .isInstanceOf(IllegalStateException.class);
        assertThat(paymob.requests).isEmpty();
    }

    @Test
    void refusesAnAddressWithoutAPerson() {
        Address nobody = new Address("Tahrir 1", "Cairo", null, null, "EG", null, null);

        assertThatThrownBy(() -> gateway.start(request("20.00", "EGP", nobody)))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("recipientName");
        assertThat(paymob.requests).isEmpty();
    }

    @ParameterizedTest
    @CsvSource(delimiter = ';', value = { "400; {\"detail\":\"secret detail\"}", "502; <html>", "201; {}",
            "201; {\"intention_order_id\":1}", "200; ''" })
    void anAnswerWithoutAPaymentMeansPaymobIsUnavailable(int status, String answer) {
        paymob.startStatus = status;
        paymob.startAnswer = answer;

        assertThatThrownBy(() -> gateway.start(request("20.00", "EGP", HOME)))
                .isInstanceOf(PaymentUnavailableException.class).hasMessageNotContaining("secret detail");
    }

    @Test
    void whenPaymobCannotBeReachedItIsUnavailable() {
        paymob.stop();

        assertThatThrownBy(() -> gateway.start(request("20.00", "EGP", HOME)))
                .isInstanceOf(PaymentUnavailableException.class);
        assertThatThrownBy(() -> gateway.findTransaction("5")).isInstanceOf(PaymentUnavailableException.class);
    }

    @Test
    void looksUpTheLatestTransaction() {
        JsonNode transaction = FakePaymob.transaction("5", 2000);
        paymob.lookupStatus = 200;
        paymob.lookupAnswer = transaction.toString();

        assertThat(gateway.findTransaction("5")).hasValueSatisfying(found -> {
            assertThat(found.id()).isEqualTo(transaction.get("id").asText());
            assertThat(found.succeeded()).isTrue();
        });
        assertThat(paymob.requests.get(0).body().get("api_key").asText()).isEqualTo("the-api-key");
        assertThat(paymob.requests.get(1).body().get("auth_token").asText()).isEqualTo("the-token");
        assertThat(paymob.requests.get(1).body().get("order_id").asText()).isEqualTo("5");
    }

    @Test
    void nobodyPaidYet() {
        assertThat(gateway.findTransaction("5")).isEmpty();
    }

    @Test
    void anAnswerAboutAnotherOrderIsNotUsed() {
        paymob.lookupStatus = 200;
        paymob.lookupAnswer = FakePaymob.transaction("6", 2000).toString();

        assertThat(gateway.findTransaction("5")).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(ints = { 401, 500 })
    void aFailedLookupIsNotTheSameAsNoPayment(int status) {
        paymob.lookupStatus = status;
        assertThatThrownBy(() -> gateway.findTransaction("5")).isInstanceOf(PaymentUnavailableException.class);

        paymob.reset();
        paymob.loginStatus = status;
        assertThatThrownBy(() -> gateway.findTransaction("5")).isInstanceOf(PaymentUnavailableException.class);
    }

    private static PaymentRequest request(String amount, String currency, Address address) {
        return new PaymentRequest("p-1", Money.of(amount, currency), address, "mona@example.com",
                Instant.now().plusSeconds(300));
    }

    private static JsonNode json(String text) throws Exception {
        return new ObjectMapper().readTree(text);
    }
}
