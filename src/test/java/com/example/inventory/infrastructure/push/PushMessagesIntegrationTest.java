package com.example.inventory.infrastructure.push;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.locks.LockSupport;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import com.example.inventory.TestOrders;
import com.example.inventory.application.RetryingTransaction;
import com.example.inventory.application.commands.DeliverOrderCommand;
import com.example.inventory.application.commands.ShipOrderCommand;
import com.example.inventory.application.handlers.DeliverOrderCommandHandler;
import com.example.inventory.application.handlers.ShipOrderCommandHandler;
import com.example.inventory.application.ports.PushDevices;
import com.example.inventory.domain.entities.Order;
import com.example.inventory.domain.repositories.OrderRepository;
import com.example.inventory.domain.valueobjects.Money;
import com.example.inventory.domain.valueobjects.OrderItem;
import com.example.inventory.domain.valueobjects.OrderStatus;
import com.example.inventory.domain.valueobjects.SKU;

/** Every test has a customer of its own with one phone, and starts without waiting messages. */
@SpringBootTest
@ActiveProfiles("test")
class PushMessagesIntegrationTest {

    private static final Instant JUST_NOW = Instant.now();

    @Autowired
    private PushMessages messages;

    @Autowired
    private PaymentReminderJob reminderJob;

    @Autowired
    private PushDevices devices;

    @Autowired
    private OrderRepository orders;

    @Autowired
    private ShipOrderCommandHandler shipOrder;

    @Autowired
    private DeliverOrderCommandHandler deliverOrder;

    @Autowired
    private RetryingTransaction transaction;

    @Autowired
    private JdbcTemplate jdbc;

    private final String customer = "user-" + UUID.randomUUID();
    private String login;

    @BeforeEach
    void aCustomerWithOnePhone() {
        jdbc.update("DELETE FROM push_devices");
        jdbc.update("INSERT INTO accounts (external_id, username, email, password_hash, roles)"
                + " VALUES (?, ?, ?, 'x', 'CUSTOMER')", "id-" + customer, customer, customer + "@example.com");
        login = logIn(customer, "phone-1");
    }

    @Test
    void theCustomerIsToldThatTheOrderIsOnItsWayAndThatItArrived() {
        String order = paidOrder(customer);

        shipOrder.handle(new ShipOrderCommand(order));

        WaitingMessage shipped = messages.next().orElseThrow();
        assertThat(shipped.type()).isEqualTo(PushMessageType.ORDER_SHIPPED);
        assertThat(shipped.orderId()).isEqualTo(order);
        assertThat(shipped.installationId()).isEqualTo("phone-1");
        assertThat(shipped.expiresAt()).isBetween(JUST_NOW.plus(Duration.ofDays(3)),
                Instant.now().plus(Duration.ofDays(3)));
        messages.finish(shipped);

        deliverOrder.handle(new DeliverOrderCommand(order));

        WaitingMessage delivered = messages.next().orElseThrow();
        assertThat(delivered.type()).isEqualTo(PushMessageType.ORDER_DELIVERED);
        messages.finish(delivered);
        assertThat(messages.next()).isEmpty();
    }

    @Test
    void everyPhoneOfTheCustomerGetsItAndNobodyElse() {
        logIn(customer, "phone-2");
        String other = "other-" + customer;
        jdbc.update("INSERT INTO accounts (external_id, username, email, password_hash, roles)"
                + " VALUES (?, ?, ?, 'x', 'CUSTOMER')", "id-" + other, other, other + "@example.com");
        logIn(other, "phone-of-someone-else");

        shipOrder.handle(new ShipOrderCommand(paidOrder(customer)));

        assertThat(waitingPhones()).containsExactlyInAnyOrder("phone-1", "phone-2");
    }

    @Test
    void anOrderThatIsRolledBackLeavesNoMessage() {
        String order = paidOrder(customer);

        assertThatThrownBy(() -> transaction.execute(() -> {
            shipOrder.handle(new ShipOrderCommand(order));
            throw new IllegalArgumentException("fails after shipping");
        })).isInstanceOf(IllegalArgumentException.class);

        assertThat(waitingPhones()).isEmpty();
    }

    @Test
    void aLoginThatIsOutOfDateGetsNothing() {
        String order = paidOrder(customer);
        expireLogin();

        shipOrder.handle(new ShipOrderCommand(order));

        assertThat(waitingPhones()).isEmpty();
    }

    @Test
    void aLoginThatEndsWhileAMessageWaitsGetsNothing() {
        shipOrder.handle(new ShipOrderCommand(paidOrder(customer)));

        expireLogin();

        assertThat(messages.next()).isEmpty();
    }

    /** The order was already delivered when the phone could be reached again. */
    @Test
    void aMessageThatIsNoLongerTrueIsSkipped() {
        String order = paidOrder(customer);
        shipOrder.handle(new ShipOrderCommand(order));
        deliverOrder.handle(new DeliverOrderCommand(order));

        assertThat(messages.next()).map(WaitingMessage::type).contains(PushMessageType.ORDER_DELIVERED);
        messages.finish(messages.next().orElseThrow());
        assertThat(messages.next()).isEmpty();
    }

    @Test
    void aLogoutAtTheSameMomentDoesNotFailTheOrder() throws Exception {
        String order = paidOrder(customer);
        CountDownLatch loggedOut = new CountDownLatch(1);
        try (ExecutorService threads = Executors.newSingleThreadExecutor()) {
            Future<?> logout = threads.submit(() -> transaction.execute(() -> {
                jdbc.update("DELETE FROM login_sessions WHERE id = ?", login);
                loggedOut.countDown();
                LockSupport.parkNanos(Duration.ofMillis(300).toNanos());
                return null;
            }));
            loggedOut.await();

            shipOrder.handle(new ShipOrderCommand(order));

            logout.get();
        }
        assertThat(orders.findById(order).orElseThrow().getStatus()).isEqualTo(OrderStatus.SHIPPED);
        assertThat(waitingPhones()).isEmpty();
    }

    @Test
    void theCustomerIsRemindedOnceWhenFiveMinutesAreLeft() {
        String order = unpaidOrder(Duration.ofMinutes(4));

        reminderJob.remind();
        reminderJob.remind();

        WaitingMessage reminder = messages.next().orElseThrow();
        assertThat(reminder.type()).isEqualTo(PushMessageType.PAYMENT_REMINDER);
        assertThat(reminder.orderId()).isEqualTo(order);
        assertThat(reminder.expiresAt()).isBetween(JUST_NOW.plus(Duration.ofMinutes(3)),
                Instant.now().plus(Duration.ofMinutes(4)));
        messages.finish(reminder);

        messages.removeOutdated();
        reminderJob.remind();
        assertThat(messages.next()).isEmpty();
    }

    @Test
    void thereIsNoReminderWhenItIsTooEarlyOrTooLateOrPaid() {
        unpaidOrder(Duration.ofMinutes(6));
        unpaidOrder(Duration.ofMinutes(-1));
        setReservedUntil(paidOrder(customer), Duration.ofMinutes(4));

        reminderJob.remind();

        assertThat(waitingPhones()).isEmpty();
    }

    @Test
    void aReminderIsNotSentAfterThePayment() {
        String id = unpaidOrder(Duration.ofMinutes(4));
        reminderJob.remind();

        Order order = orders.findById(id).orElseThrow();
        order.pay();
        orders.save(order);

        assertThat(messages.next()).isEmpty();
    }

    @Test
    void aMessageThatFailedWaitsBehindTheOthers() {
        String first = unpaidOrder(Duration.ofMinutes(4));
        reminderJob.remind();
        shipOrder.handle(new ShipOrderCommand(paidOrder(customer)));

        assertThat(messages.next().orElseThrow().orderId()).isEqualTo(first);
        messages.retryLater(messages.next().orElseThrow());

        assertThat(messages.next()).map(WaitingMessage::type).contains(PushMessageType.ORDER_SHIPPED);
    }

    @Test
    void aPhoneThatIsGoneIsForgotten() {
        shipOrder.handle(new ShipOrderCommand(paidOrder(customer)));

        messages.forgetPhone(messages.next().orElseThrow());

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM push_devices", Integer.class)).isZero();
        assertThat(messages.next()).isEmpty();
    }

    /** The app got a new address while the old one was being tried. */
    @Test
    void aNewAddressSurvivesTheEndOfTheOldOne() {
        shipOrder.handle(new ShipOrderCommand(paidOrder(customer)));
        WaitingMessage toOldAddress = messages.next().orElseThrow();
        transaction.execute(() -> devices.register(login, "phone-1-new"));

        messages.forgetPhone(toOldAddress);

        assertThat(messages.next()).map(WaitingMessage::installationId).contains("phone-1-new");
    }

    @Test
    void messagesThatAreOutOfDateAreRemovedAndNeverSent() {
        shipOrder.handle(new ShipOrderCommand(paidOrder(customer)));
        jdbc.update("UPDATE push_messages SET expires_at = CURRENT_TIMESTAMP - INTERVAL '1' MINUTE");

        assertThat(messages.next()).isEmpty();
        messages.removeOutdated();

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM push_messages", Integer.class)).isZero();
    }

    private List<String> waitingPhones() {
        return jdbc.queryForList("SELECT d.installation_id FROM push_messages m"
                + " JOIN push_devices d ON d.session_id = m.session_id", String.class);
    }

    private String logIn(String username, String phone) {
        String id = "login-" + UUID.randomUUID();
        jdbc.update("INSERT INTO login_sessions (id, account_id, current_token_id, rotated_at, expires_at)"
                + " VALUES (?, ?, 'token', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP + INTERVAL '1' HOUR)", id,
                "id-" + username);
        transaction.execute(() -> devices.register(id, phone));
        return id;
    }

    private void expireLogin() {
        jdbc.update("UPDATE login_sessions SET expires_at = CURRENT_TIMESTAMP - INTERVAL '1' MINUTE WHERE id = ?",
                login);
    }

    private String paidOrder(String username) {
        Order order = newOrder(username);
        order.pay();
        orders.save(order);
        return order.getId();
    }

    private String unpaidOrder(Duration timeLeft) {
        String id = orders.save(newOrder(customer)).getId();
        setReservedUntil(id, timeLeft);
        return id;
    }

    private void setReservedUntil(String orderId, Duration timeLeft) {
        jdbc.update("UPDATE orders SET reserved_until = ? WHERE external_id = ?",
                OffsetDateTime.now(ZoneOffset.UTC).plus(timeLeft), orderId);
    }

    private static Order newOrder(String username) {
        return TestOrders.create("order-" + UUID.randomUUID(), username,
                List.of(new OrderItem("LAMP", "Lamp", 1, Money.of("10.00", "USD"), SKU.of("LAMP"))), Instant.now());
    }
}
