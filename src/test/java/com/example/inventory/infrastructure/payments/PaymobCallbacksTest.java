package com.example.inventory.infrastructure.payments;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.example.inventory.domain.valueobjects.Money;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

class PaymobCallbacksTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final PaymobCallbacks callbacks = new PaymobCallbacks(settings(FakePaymob.HMAC_SECRET));
    private final ObjectNode transaction = FakePaymob.transaction("4778239", 2000);

    /** The example from Paymob's documentation, which shows the text that is signed. */
    @Test
    void theSignedTextIsTheOneFromPaymobsDocumentation() throws Exception {
        JsonNode example = JSON.readTree("""
                {"amount_cents":100,"created_at":"2020-03-25T18:39:44.719228","currency":"EGP","error_occured":false,
                 "has_parent_transaction":false,"id":2556706,"integration_id":6741,"is_3d_secure":true,"is_auth":false,
                 "is_capture":false,"is_refunded":false,"is_standalone_payment":true,"is_voided":false,
                 "order":{"id":4778239},"owner":4705,"pending":false,
                 "source_data":{"pan":"2346","sub_type":"MasterCard","type":"card"},"success":true}""");

        assertThat(PaymobCallbacks.signedText(example, "")).isEqualTo("1002020-03-25T18:39:44.719228EGPfalsefalse"
                + "25567066741truefalsefalsefalsetruefalse47782394705false2346MasterCardcardtrue");
    }

    /** Test case 2 of RFC 4231, so that the signature is not only compared with itself. */
    @Test
    void signsWithHmacSha512() {
        assertThat(PaymobCallbacks.sign("what do ya want for nothing?", "Jefe")).isEqualTo(
                "164b7a7bfcf819e2e395fbe73b56e0a387bd64222e831fd610270cd7ea2505549758bf75c05a994a6d034f65f8f0e6fd"
                        + "caeab1a34d4a6b4b636e070a38bce737");
    }

    @Test
    void aSignedMessageIsGenuine() {
        assertThat(callbacks.isGenuine(message(), FakePaymob.signature(transaction))).isTrue();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = { "", "abc" })
    void aMessageWithoutAProperSignatureIsForged(String signature) {
        assertThat(callbacks.isGenuine(message(), signature)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = { "amount_cents", "currency", "id", "integration_id", "success", "pending" })
    void changingASignedFieldBreaksTheSignature(String field) {
        String signature = FakePaymob.signature(transaction);

        transaction.put(field, "7");

        assertThat(callbacks.isGenuine(message(), signature)).isFalse();
    }

    @Test
    void theOrderIdIsSignedToo() {
        String signature = FakePaymob.signature(transaction);

        ((ObjectNode) transaction.get("order")).put("id", 1);

        assertThat(callbacks.isGenuine(message(), signature)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = { "", "None", "null" })
    void anEmptyFieldCanBeSignedInAnyWay(String nothing) {
        ((ObjectNode) transaction.get("source_data")).putNull("pan");
        String signature = PaymobCallbacks.sign(PaymobCallbacks.signedText(transaction, nothing),
                FakePaymob.HMAC_SECRET);

        assertThat(callbacks.isGenuine(message(), signature)).isTrue();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = { "", " " })
    void withoutASecretNothingIsGenuine(String secret) {
        assertThat(new PaymobCallbacks(settings(secret)).isGenuine(message(), FakePaymob.signature(transaction)))
                .isFalse();
    }

    @Test
    void readsAPayment() {
        assertThat(callbacks.read(message())).hasValueSatisfying(read -> {
            assertThat(read.id()).isEqualTo(transaction.get("id").asText());
            assertThat(read.gatewayOrderId()).isEqualTo("4778239");
            assertThat(read.succeeded()).isTrue();
            assertThat(read.amount()).isEqualTo(Money.of("20.00", "EGP"));
            assertThat(read.offeredMethod()).isTrue();
        });
    }

    @Test
    void aDeclinedCardIsAFailedPayment() {
        transaction.put("success", false);

        assertThat(callbacks.read(message())).hasValueSatisfying(read -> assertThat(read.succeeded()).isFalse());
    }

    @Test
    void recognizesAMethodThatWasNotOffered() {
        transaction.put("integration_id", 999);

        assertThat(callbacks.read(message())).hasValueSatisfying(read -> assertThat(read.offeredMethod()).isFalse());
    }

    /** They say success too, but bring no money. */
    @ParameterizedTest
    @ValueSource(strings = { "pending", "has_parent_transaction", "is_refunded", "is_voided", "is_auth", "is_capture" })
    void anythingButAFinishedPaymentIsLeftOut(String field) {
        transaction.put(field, true);

        assertThat(callbacks.read(message())).isEmpty();
    }

    @Test
    void anAmountThatMakesNoSenseIsLeftOut() {
        transaction.put("amount_cents", -1);
        assertThat(callbacks.read(message())).isEmpty();
        transaction.put("amount_cents", "2000");
        assertThat(callbacks.read(message())).isEmpty();
    }

    @Test
    void aMessageAboutSomethingElseIsLeftOut() {
        assertThat(callbacks.read(JSON.createObjectNode())).isEmpty();
    }

    private JsonNode message() {
        return JSON.createObjectNode().put("type", "TRANSACTION").set("obj", transaction);
    }

    static PaymobSettings settings(String hmacSecret) {
        return new PaymobSettings(URI.create("http://localhost:1"), "the-secret-key", "the-public-key", "the-api-key",
                hmacSecret, "111", "222", "https://shop.example/api/payments/paymob/callback");
    }
}
