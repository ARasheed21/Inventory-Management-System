package com.example.inventory.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.example.inventory.infrastructure.jobs.PaymentCheckJob;
import com.example.inventory.infrastructure.jobs.RefundJob;
import com.example.inventory.infrastructure.jobs.ReservationTimeoutJob;
import com.example.inventory.infrastructure.payments.FakePaymob;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.zaxxer.hikari.HikariDataSource;

/** Paying with real keys against a stand-in for Paymob. Every order is for 2 of 10 lamps at 10 EGP. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Sql("/payment-test-data.sql")
class PaymobPaymentIntegrationTest {

    private static final FakePaymob PAYMOB = new FakePaymob();
    private static final String PERSON = ",\"recipientName\":\"Mona Ali\",\"phone\":\"+201001234567\"";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private HikariDataSource pool;

    @Autowired
    private PaymentCheckJob checkJob;

    @Autowired
    private ReservationTimeoutJob timeoutJob;

    @Autowired
    private RefundJob refundJob;

    private String customer;

    @DynamicPropertySource
    static void usePaymob(DynamicPropertyRegistry settings) {
        settings.add("payments.paymob.base-url", PAYMOB::address);
        settings.add("payments.paymob.secret-key", () -> "the-secret-key");
        settings.add("payments.paymob.public-key", () -> "the-public-key");
        settings.add("payments.paymob.api-key", () -> "the-api-key");
        settings.add("payments.paymob.hmac-secret", () -> FakePaymob.HMAC_SECRET);
        settings.add("payments.paymob.card-integration-id", () -> FakePaymob.CARD);
        settings.add("payments.paymob.wallet-integration-id", () -> FakePaymob.WALLET);
        settings.add("payments.paymob.callback-url", () -> "https://shop.example/api/payments/paymob/callback");
    }

    @BeforeEach
    void login() throws Exception {
        PAYMOB.reset();
        customer = TestAuthHelper.obtainAccessToken(mockMvc, objectMapper, "customer", "customer");
    }

    /** Other tests share the database and delete all orders, which payments would prevent. */
    @AfterEach
    void removePayments() {
        jdbc.update("DELETE FROM payment_transactions");
        jdbc.update("DELETE FROM payments");
    }

    @AfterAll
    static void stopPaymob() {
        PAYMOB.stop();
    }

    // Starting

    @Test
    void theCustomerGetsTheKeysToTheCheckout() throws Exception {
        String order = placeOrder();

        startPayment(order).andExpect(status().isOk())
                .andExpect(jsonPath("$.provider").value("PAYMOB"))
                .andExpect(jsonPath("$.publicKey").value("the-public-key"))
                .andExpect(jsonPath("$.clientSecret").value("the-client-secret"))
                .andExpect(header().string("Cache-Control", "no-store"));

        JsonNode sent = PAYMOB.requests.getFirst().body();
        assertThat(sent.get("amount").asLong()).isEqualTo(2000);
        assertThat(sent.at("/billing_data/email").asText()).isEqualTo("customer@example.com");
        assertThat(statusOf(order)).isEqualTo("PENDING");
        assertThat(count("payments WHERE status = 'STARTED' AND amount = 20 AND currency = 'EGP'")).isEqualTo(1);
    }

    @Test
    void nobodyCanPayWithoutPaymob() throws Exception {
        String order = placeOrder();

        mockMvc.perform(post("/api/orders/" + order + "/payment").header("Authorization", "Bearer " + customer))
                .andExpect(status().isConflict());

        assertThat(statusOf(order)).isEqualTo("PENDING");
    }

    @Test
    void someoneElsesOrderCannotBePaid() throws Exception {
        String order = placeOrder();
        customer = TestAuthHelper.registerCustomer(mockMvc, objectMapper);

        startPayment(order).andExpect(status().isNotFound());

        assertThat(PAYMOB.requests).isEmpty();
    }

    @Test
    void payingNeedsALogin() throws Exception {
        mockMvc.perform(post("/api/orders/" + placeOrder() + "/payment-session")).andExpect(status().isUnauthorized());
    }

    @Test
    void aCancelledOrExpiredOrderCannotBePaid() throws Exception {
        String cancelled = placeOrder();
        cancel(cancelled);
        String expired = placeOrder();
        endReservation(expired, "10 SECOND");

        startPayment(cancelled).andExpect(status().isConflict());
        startPayment(expired).andExpect(status().isConflict());

        assertThat(PAYMOB.requests).isEmpty();
    }

    @Test
    void anOrderThatPaymobCannotTakeIsRefusedWithTheReason() throws Exception {
        startPayment(placeOrder("IMPORT", PERSON)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("EGP")));
        String old = placeOrder();
        jdbc.update("UPDATE orders SET shipping_phone = NULL WHERE external_id = ?", old);
        startPayment(old).andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("phone")));
    }

    @Test
    void whenPaymobIsDownTheCustomerCanTryAgain() throws Exception {
        String order = placeOrder();
        PAYMOB.startStatus = 500;

        startPayment(order).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("No new payment")));
        assertThat(count("payments")).isZero();

        PAYMOB.reset();
        startPayment(order).andExpect(status().isOk());
    }

    @Test
    void anOrderCancelledWhilePaymobAnswersIsNotPaid() throws Exception {
        String order = placeOrder();
        PAYMOB.whileStarting = () -> jdbc.update(
                "UPDATE orders SET status = 'CANCELLED', version = version + 1 WHERE external_id = ?", order);

        startPayment(order).andExpect(status().isConflict())
                .andExpect(jsonPath("$.clientSecret").doesNotExist());

        assertThat(count("payments")).isZero();
    }

    @Test
    void noDatabaseConnectionIsHeldWhilePaymobAnswers() throws Exception {
        String order = placeOrder();
        AtomicInteger connections = new AtomicInteger(-1);
        PAYMOB.whileStarting = () -> connections.set(pool.getHikariPoolMXBean().getActiveConnections());

        startPayment(order).andExpect(status().isOk());

        assertThat(connections).hasValue(0);
    }

    /** The customer can close the checkout after paying, before any news has arrived. */
    @Test
    void anOrderThatIsAlreadyPaidAtPaymobIsNotPaidAgain() throws Exception {
        String order = placeOrder();
        ObjectNode transaction = payment(order);
        PAYMOB.reset();
        PAYMOB.lookupStatus = 200;
        PAYMOB.lookupAnswer = transaction.toString();

        startPayment(order).andExpect(status().isConflict())
                .andExpect(jsonPath("$.clientSecret").doesNotExist());

        assertThat(statusOf(order)).isEqualTo("PAID");
        assertStock(8, 0);
        assertThat(count("payments")).isEqualTo(1);
        assertThat(PAYMOB.requests).noneMatch(request -> request.path().equals("/v1/intention/"));
    }

    @Test
    void afterACheckoutClosedWithoutPayingTheCustomerCanStartAgain() throws Exception {
        String order = placeOrder();
        payment(order);

        startPayment(order).andExpect(status().isOk());

        assertThat(lookups()).isEqualTo(1);
        assertThat(count("payments WHERE status = 'STARTED'")).isEqualTo(2);
    }

    @Test
    void whileTheLastPaymentIsUnknownNoOtherOneStarts() throws Exception {
        String order = placeOrder();
        payment(order);
        PAYMOB.lookupStatus = 500;

        startPayment(order).andExpect(status().isServiceUnavailable());

        assertThat(count("payments")).isEqualTo(1);
    }

    // Callbacks

    @Test
    void aConfirmedPaymentPaysTheOrderAndTakesItsUnits() throws Exception {
        String order = placeOrder();
        ObjectNode transaction = payment(order);

        callback(transaction).andExpect(status().isOk());

        assertThat(statusOf(order)).isEqualTo("PAID");
        assertStock(8, 0);
        assertThat(count("payments WHERE status = 'SUCCEEDED'")).isEqualTo(1);
        assertThat(count("payment_transactions WHERE succeeded = TRUE AND refund_status = 'NONE'")).isEqualTo(1);
    }

    @Test
    void aForgedMessageChangesNothing() throws Exception {
        String order = placeOrder();
        ObjectNode transaction = payment(order);

        callback(transaction, null).andExpect(status().isUnauthorized());
        callback(transaction, "0".repeat(128)).andExpect(status().isUnauthorized());
        String signature = FakePaymob.signature(transaction.deepCopy().put("success", false));
        callback(transaction, signature).andExpect(status().isUnauthorized());

        assertUnpaid(order);
    }

    @Test
    void aRepeatedMessageChangesNothing() throws Exception {
        String order = placeOrder();
        ObjectNode transaction = payment(order);

        callback(transaction).andExpect(status().isOk());
        callback(transaction).andExpect(status().isOk());

        assertStock(8, 0);
        assertThat(count("payment_transactions")).isEqualTo(1);
        assertThat(refundsDue()).isZero();
    }

    @Test
    void theSameMessageManyTimesAtOncePaysOnce() throws Exception {
        String order = placeOrder();
        ObjectNode transaction = payment(order);
        Callable<Integer> send = () -> callback(transaction).andReturn().getResponse().getStatus();

        try (ExecutorService senders = Executors.newFixedThreadPool(4)) {
            for (var answer : senders.invokeAll(List.of(send, send, send, send))) {
                assertThat(answer.get()).isEqualTo(200);
            }
        }

        assertThat(statusOf(order)).isEqualTo("PAID");
        assertStock(8, 0);
        assertThat(refundsDue()).isZero();
    }

    @ParameterizedTest
    @CsvSource({ "amount_cents, 1", "amount_cents, 200000", "integration_id, 999" })
    void aPaymentThatIsNotAsAgreedDoesNotPayTheOrder(String field, long value) throws Exception {
        String order = placeOrder();
        ObjectNode transaction = payment(order).put(field, value);

        callback(transaction).andExpect(status().isOk());

        assertUnpaid(order);
        assertThat(refundsDue()).isEqualTo(1);
    }

    @Test
    void aPaymentInAnotherCurrencyDoesNotPayTheOrder() throws Exception {
        String order = placeOrder();

        callback(payment(order).put("currency", "USD")).andExpect(status().isOk());

        assertUnpaid(order);
        assertThat(refundsDue()).isEqualTo(1);
    }

    /** Our reference is not signed, so whoever changes it must not reach another order. */
    @Test
    void theUnsignedReferenceDoesNotDecideWhichOrderIsPaid() throws Exception {
        String cheap = placeOrder();
        ObjectNode transaction = payment(cheap);
        String other = placeOrder();
        startPayment(other).andExpect(status().isOk());
        String otherPayment = jdbc.queryForObject("SELECT id FROM payments WHERE order_id = ?", String.class, other);
        ((ObjectNode) transaction.get("order")).put("merchant_order_id", "inv-" + otherPayment);

        callback(transaction).andExpect(status().isOk());

        assertThat(statusOf(cheap)).isEqualTo("PAID");
        assertThat(statusOf(other)).isEqualTo("PENDING");
    }

    @Test
    void moneyForACancelledOrderMustBeRefunded() throws Exception {
        String order = placeOrder();
        ObjectNode transaction = payment(order);
        cancel(order);

        callback(transaction).andExpect(status().isOk());

        assertThat(statusOf(order)).isEqualTo("CANCELLED");
        assertStock(10, 0);
        assertThat(refundsDue()).isEqualTo(1);
    }

    @Test
    void theSecondPaymentForAnOrderMustBeRefunded() throws Exception {
        String order = placeOrder();
        ObjectNode first = payment(order);
        ObjectNode second = payment(order);

        callback(first).andExpect(status().isOk());
        callback(second).andExpect(status().isOk());

        assertThat(statusOf(order)).isEqualTo("PAID");
        assertStock(8, 0);
        assertThat(jdbc.queryForObject("SELECT id FROM payment_transactions WHERE refund_status = 'DUE'",
                String.class)).isEqualTo(second.get("id").asText());
    }

    @Test
    void afterADeclinedCardTheNextOneCanPay() throws Exception {
        String order = placeOrder();
        ObjectNode declined = payment(order).put("success", false);
        ObjectNode accepted = FakePaymob.transaction(PAYMOB.lastOrderId, 2000);

        callback(declined).andExpect(status().isOk());
        assertUnpaid(order);
        callback(accepted).andExpect(status().isOk());

        assertThat(statusOf(order)).isEqualTo("PAID");
        assertThat(refundsDue()).isZero();
    }

    @Test
    void aFailureThatPaymobCorrectsPaysTheOrder() throws Exception {
        String order = placeOrder();
        ObjectNode transaction = payment(order).put("success", false);
        callback(transaction).andExpect(status().isOk());

        callback(transaction.put("success", true)).andExpect(status().isOk());

        assertThat(statusOf(order)).isEqualTo("PAID");
        assertThat(count("payment_transactions")).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = { "pending", "has_parent_transaction", "is_refunded", "is_voided" })
    void aMessageThatBringsNoMoneyPaysNothing(String field) throws Exception {
        String order = placeOrder();

        callback(payment(order).put(field, true)).andExpect(status().isOk());

        assertUnpaid(order);
        assertThat(count("payment_transactions")).isZero();
    }

    /** The Paymob account is shared with other projects. */
    @Test
    void aPaymentOfAnotherProjectIsIgnored() throws Exception {
        callback(FakePaymob.transaction("987654321", 2000)).andExpect(status().isOk());

        assertThat(count("payment_transactions")).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = { "", "not json", "{" })
    void aMessageThatCannotBeReadIsRefused(String body) throws Exception {
        mockMvc.perform(post("/api/payments/paymob/callback?hmac=1").content(body)).andExpect(status().isBadRequest());
    }

    @Test
    void aHugeMessageIsRefused() throws Exception {
        mockMvc.perform(post("/api/payments/paymob/callback?hmac=1").content("[" + " ".repeat(64 * 1024) + "]"))
                .andExpect(status().isBadRequest());
    }

    // Lost callbacks

    @Test
    void aLostMessageIsMadeUpForByAsking() throws Exception {
        String order = placeOrder();
        ObjectNode transaction = payment(order);
        PAYMOB.lookupStatus = 200;
        PAYMOB.lookupAnswer = transaction.toString();

        checkJob.checkOpenPayments();
        assertUnpaid(order); // the first check is due after a minute

        makeChecksDue();
        checkJob.checkOpenPayments();
        assertThat(statusOf(order)).isEqualTo("PAID");

        callback(transaction).andExpect(status().isOk());
        assertStock(8, 0);
        assertThat(refundsDue()).isZero();
    }

    @Test
    void aPaymentThatNobodyMadeIsAskedAboutAgainLater() throws Exception {
        String order = placeOrder();
        payment(order);
        makeChecksDue();

        checkJob.checkOpenPayments();
        checkJob.checkOpenPayments();

        assertUnpaid(order);
        assertThat(lookups()).isEqualTo(1);
        assertThat(count("payments WHERE status = 'STARTED' AND next_check_at > CURRENT_TIMESTAMP")).isEqualTo(1);
    }

    @Test
    void afterADayNobodyAsksAnyMore() throws Exception {
        payment(placeOrder());
        makeChecksDue();
        jdbc.update("UPDATE payments SET created_at = CURRENT_TIMESTAMP - INTERVAL '25' HOUR");

        checkJob.checkOpenPayments();
        makeChecksDue();
        checkJob.checkOpenPayments();

        assertThat(lookups()).isEqualTo(1);
        assertThat(count("payments WHERE status = 'ABANDONED'")).isEqualTo(1);
    }

    @Test
    void whenPaymobIsDownThePaymentsAreAskedAboutLater() throws Exception {
        payment(placeOrder());
        payment(placeOrder());
        makeChecksDue();
        PAYMOB.lookupStatus = 500;

        checkJob.checkOpenPayments();

        assertThat(lookups()).isEqualTo(1);
        assertThat(count("payments WHERE next_check_at > CURRENT_TIMESTAMP")).isEqualTo(1);
    }

    // Refunds

    @Test
    void moneyForACancelledOrderIsRefundedOnce() throws Exception {
        String transaction = latePayment();

        refundJob.refundWhatPaidForNothing();
        assertThat(refundStatusOf(transaction)).isEqualTo("REQUESTED");
        makeRefundsDue();
        refundJob.refundWhatPaidForNothing();
        makeRefundsDue();
        refundJob.refundWhatPaidForNothing();

        assertThat(refundStatusOf(transaction)).isEqualTo("REFUNDED");
        assertThat(refunds()).isEqualTo(1);
        JsonNode sent = PAYMOB.requests.stream().filter(this::isRefund).findFirst().orElseThrow().body();
        assertThat(sent.get("transaction_id").asText()).isEqualTo(transaction);
        assertThat(sent.get("amount_cents").asLong()).isEqualTo(2000);
    }

    @Test
    void ofTwoPaymentsOnlyTheSecondIsRefunded() throws Exception {
        String order = placeOrder();
        ObjectNode first = payment(order);
        ObjectNode second = payment(order);
        callback(first).andExpect(status().isOk());
        callback(second).andExpect(status().isOk());

        refundJob.refundWhatPaidForNothing();
        makeRefundsDue();
        refundJob.refundWhatPaidForNothing();

        assertThat(refundStatusOf(first.get("id").asText())).isEqualTo("NONE");
        assertThat(refundStatusOf(second.get("id").asText())).isEqualTo("REFUNDED");
        assertThat(refunds()).isEqualTo(1);
        assertThat(statusOf(order)).isEqualTo("PAID");
    }

    /** What was really charged goes back, not what the order costs. */
    @Test
    void aWrongAmountIsRefundedAsItArrived() throws Exception {
        callback(payment(placeOrder()).put("amount_cents", 150)).andExpect(status().isOk());

        refundJob.refundWhatPaidForNothing();

        assertThat(PAYMOB.requests.stream().filter(this::isRefund).findFirst().orElseThrow().body()
                .get("amount_cents").asLong()).isEqualTo(150);
    }

    @Test
    void whenTheRefundIsUncertainItIsNeverRequestedAgain() throws Exception {
        String transaction = latePayment();
        PAYMOB.refundStatus = 504;
        PAYMOB.refundAnswer = "";

        for (int i = 0; i < 50; i++) {
            refundJob.refundWhatPaidForNothing();
            makeRefundsDue();
        }
        assertThat(refunds()).isEqualTo(1);
        assertThat(refundStatusOf(transaction)).isEqualTo("STUCK");

        PAYMOB.refunded = true; // by hand, in the dashboard
        refundJob.refundWhatPaidForNothing();
        assertThat(refundStatusOf(transaction)).isEqualTo("REFUNDED");
        assertThat(refunds()).isEqualTo(1);
    }

    /** For example because the account at Paymob holds too little money today. */
    @Test
    void aRefusedRefundIsRequestedAgainLater() throws Exception {
        String transaction = latePayment();
        PAYMOB.refundStatus = 400;
        PAYMOB.refundAnswer = "{}";
        refundJob.refundWhatPaidForNothing();
        assertThat(refundStatusOf(transaction)).isEqualTo("DUE");
        refundJob.refundWhatPaidForNothing();
        assertThat(refunds()).isEqualTo(1); // not before a minute has passed

        PAYMOB.refundStatus = 201;
        PAYMOB.refundAnswer = null;
        makeRefundsDue();
        refundJob.refundWhatPaidForNothing();
        makeRefundsDue();
        refundJob.refundWhatPaidForNothing();

        assertThat(refundStatusOf(transaction)).isEqualTo("REFUNDED");
        assertThat(refunds()).isEqualTo(2);
    }

    @Test
    void moneyThatWasRefundedByHandIsNotRefundedAgain() throws Exception {
        String transaction = latePayment();
        PAYMOB.refunded = true;

        refundJob.refundWhatPaidForNothing();

        assertThat(refundStatusOf(transaction)).isEqualTo("REFUNDED");
        assertThat(refunds()).isZero();
    }

    @Test
    void whilePaymobDoesNotAnswerNothingIsRefunded() throws Exception {
        String transaction = latePayment();
        PAYMOB.transactionStatus = 500;

        refundJob.refundWhatPaidForNothing();

        assertThat(refundStatusOf(transaction)).isEqualTo("DUE");
        assertThat(refunds()).isZero();
        assertThat(count("payment_transactions WHERE next_refund_check_at > CURRENT_TIMESTAMP")).isEqualTo(1);
    }

    /** As after a change from test keys to live ones. Nobody would ever hear of it if it were only tried again. */
    @Test
    void aTransactionThatPaymobDoesNotKnowIsNotRefundedAndGetsStuck() throws Exception {
        String transaction = latePayment();
        PAYMOB.transactionStatus = 404;

        for (int i = 0; i < 50; i++) {
            refundJob.refundWhatPaidForNothing();
            makeRefundsDue();
        }

        assertThat(refundStatusOf(transaction)).isEqualTo("STUCK");
        assertThat(refunds()).isZero();
    }

    /** As with two servers, or a job that overlaps with itself. */
    @Test
    void manyJobsAtOnceRefundOnce() throws Exception {
        String transaction = latePayment();
        Callable<Void> job = () -> {
            refundJob.refundWhatPaidForNothing();
            return null;
        };

        try (ExecutorService jobs = Executors.newFixedThreadPool(4)) {
            for (var result : jobs.invokeAll(List.of(job, job, job, job))) {
                result.get();
            }
        }

        assertThat(refunds()).isEqualTo(1);
        assertThat(refundStatusOf(transaction)).isIn("REQUESTED", "REFUNDED");
    }

    @Test
    void aRepeatedMessageDoesNotStartTheRefundAgain() throws Exception {
        String order = placeOrder();
        ObjectNode transaction = payment(order);
        cancel(order);
        callback(transaction).andExpect(status().isOk());
        refundJob.refundWhatPaidForNothing();
        makeRefundsDue();
        refundJob.refundWhatPaidForNothing();

        callback(transaction).andExpect(status().isOk());
        refundJob.refundWhatPaidForNothing();

        assertThat(refundStatusOf(transaction.get("id").asText())).isEqualTo("REFUNDED");
        assertThat(refunds()).isEqualTo(1);
    }

    // What admins see

    @Test
    void anAdminSeesThePaymentsAndRefundsOfAnOrder() throws Exception {
        String order = placeOrder();
        payment(order);
        ObjectNode declined = payment(order).put("success", false);
        ObjectNode accepted = FakePaymob.transaction(PAYMOB.lastOrderId, 2000);
        cancel(order);
        callback(declined).andExpect(status().isOk());
        callback(accepted).andExpect(status().isOk());

        payments(order, "admin").andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].status").value("STARTED"))
                .andExpect(jsonPath("$[0].transactions").isEmpty())
                .andExpect(jsonPath("$[1].status").value("SUCCEEDED"))
                .andExpect(jsonPath("$[1].amount").value(20.0))
                .andExpect(jsonPath("$[1].currency").value("EGP"))
                .andExpect(jsonPath("$[1].transactions[0].id").value(declined.get("id").asText()))
                .andExpect(jsonPath("$[1].transactions[0].succeeded").value(false))
                .andExpect(jsonPath("$[1].transactions[0].refundStatus").value("NONE"))
                .andExpect(jsonPath("$[1].transactions[1].succeeded").value(true))
                .andExpect(jsonPath("$[1].transactions[1].refundStatus").value("DUE"));
    }

    @Test
    void onlyAdminsSeePayments() throws Exception {
        String order = placeOrder();

        payments(order, "customer").andExpect(status().isForbidden());
        payments(order, "warehouse").andExpect(status().isForbidden());
        payments("missing", "admin").andExpect(status().isNotFound());
        payments(order, "admin").andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
    }

    // The last minutes

    @Test
    void aPaymentInProgressKeepsTheUnitsForThreeMoreMinutes() throws Exception {
        String order = placeOrder();
        ObjectNode transaction = payment(order);
        endReservation(order, "2 MINUTE");

        timeoutJob.processExpiredReservations();
        assertThat(statusOf(order)).isEqualTo("PENDING");
        callback(transaction).andExpect(status().isOk());

        assertThat(statusOf(order)).isEqualTo("PAID");
        assertStock(8, 0);
    }

    @Test
    void afterThreeMinutesTheUnitsAreGivenBack() throws Exception {
        String order = placeOrder();
        ObjectNode transaction = payment(order);
        endReservation(order, "4 MINUTE");

        timeoutJob.processExpiredReservations();
        callback(transaction).andExpect(status().isOk());

        assertThat(statusOf(order)).isEqualTo("CANCELLED");
        assertStock(10, 0);
        assertThat(refundsDue()).isEqualTo(1);
    }

    @Test
    void withoutAPaymentTheUnitsAreGivenBackAtOnce() throws Exception {
        String order = placeOrder();
        endReservation(order, "10 SECOND");

        timeoutJob.processExpiredReservations();

        assertThat(statusOf(order)).isEqualTo("CANCELLED");
    }

    private String placeOrder() throws Exception {
        return placeOrder("LAMP", PERSON);
    }

    private String placeOrder(String product, String person) throws Exception {
        return objectMapper.readTree(mockMvc.perform(post("/api/orders").header("Authorization", "Bearer " + customer)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"customerId":"ignored","items":[{"productId":"%s","quantity":2}],
                         "shippingAddress":{"street":"Tahrir 1","city":"Cairo","country":"EG"%s}}"""
                        .formatted(product, person)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("id").asText();
    }

    private ResultActions startPayment(String order) throws Exception {
        return mockMvc.perform(post("/api/orders/" + order + "/payment-session")
                .header("Authorization", "Bearer " + customer));
    }

    /** Starts a payment and returns what Paymob will report when the customer pays. */
    private ObjectNode payment(String order) throws Exception {
        startPayment(order).andExpect(status().isOk());
        return FakePaymob.transaction(PAYMOB.lastOrderId, 2000);
    }

    private ResultActions callback(ObjectNode transaction) throws Exception {
        return callback(transaction, FakePaymob.signature(transaction));
    }

    private ResultActions callback(ObjectNode transaction, String signature) throws Exception {
        var request = post("/api/payments/paymob/callback").contentType(MediaType.APPLICATION_JSON)
                .content("{\"type\":\"TRANSACTION\",\"obj\":" + transaction + "}");
        return mockMvc.perform(signature == null ? request : request.queryParam("hmac", signature));
    }

    private void cancel(String order) throws Exception {
        mockMvc.perform(post("/api/orders/" + order + "/cancel").header("Authorization", "Bearer " + customer))
                .andExpect(status().isOk());
    }

    /** @param ago for example "4 MINUTE" */
    private void endReservation(String order, String ago) {
        String[] parts = ago.split(" ");
        jdbc.update("UPDATE orders SET reserved_until = CURRENT_TIMESTAMP - INTERVAL '" + parts[0] + "' " + parts[1]
                + " WHERE external_id = ?", order);
    }

    private void makeChecksDue() {
        jdbc.update("UPDATE payments SET next_check_at = CURRENT_TIMESTAMP - INTERVAL '1' MINUTE");
    }

    /** Pays for a cancelled order, and returns the id of the transaction. */
    private String latePayment() throws Exception {
        String order = placeOrder();
        ObjectNode transaction = payment(order);
        cancel(order);
        callback(transaction).andExpect(status().isOk());
        return transaction.get("id").asText();
    }

    private void makeRefundsDue() {
        jdbc.update("UPDATE payment_transactions SET next_refund_check_at = CURRENT_TIMESTAMP - INTERVAL '1' MINUTE"
                + " WHERE next_refund_check_at IS NOT NULL");
    }

    private String refundStatusOf(String transaction) {
        return jdbc.queryForObject("SELECT refund_status FROM payment_transactions WHERE id = ?", String.class,
                transaction);
    }

    private long refunds() {
        return PAYMOB.requests.stream().filter(this::isRefund).count();
    }

    private boolean isRefund(FakePaymob.Request request) {
        return request.path().endsWith("void_refund/refund");
    }

    private ResultActions payments(String order, String user) throws Exception {
        return mockMvc.perform(get("/api/admin/orders/" + order + "/payments").header("Authorization",
                "Bearer " + TestAuthHelper.obtainAccessToken(mockMvc, objectMapper, user, user)));
    }

    private long lookups() {
        return PAYMOB.requests.stream().filter(request -> request.path().endsWith("transaction_inquiry")).count();
    }

    private String statusOf(String order) throws Exception {
        return objectMapper.readTree(mockMvc.perform(get("/api/orders/" + order)
                .header("Authorization", "Bearer " + customer)).andReturn().getResponse().getContentAsString())
                .get("status").asText();
    }

    private void assertUnpaid(String order) throws Exception {
        assertThat(statusOf(order)).isEqualTo("PENDING");
        assertStock(10, 2);
    }

    private void assertStock(int inStock, int reserved) {
        assertThat(jdbc.queryForMap("SELECT quantity_in_stock, quantity_reserved FROM products"
                + " WHERE external_id = 'LAMP'").values().stream().map(value -> ((Number) value).intValue()))
                .containsExactly(inStock, reserved);
    }

    private int refundsDue() {
        return count("payment_transactions WHERE refund_status = 'DUE'");
    }

    private int count(String rows) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM " + rows, Integer.class);
    }
}
