package com.example.inventory.infrastructure.payments;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.Executors;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/** A stand-in for Paymob, which answers like the real one is documented to. */
public class FakePaymob {

    public static final String HMAC_SECRET = "the-hmac-secret";
    public static final long CARD = 111;
    public static final long WALLET = 222;

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final AtomicLong IDS = new AtomicLong(System.currentTimeMillis());

    private final HttpServer server;

    public record Request(String path, String authorization, JsonNode body) {
    }

    public final List<Request> requests = new ArrayList<>();
    public int startStatus;
    public String startAnswer;
    public int lookupStatus;
    public String lookupAnswer;
    public int loginStatus;
    public int refundStatus;
    /** Null: Paymob makes the refund and says so. */
    public String refundAnswer;
    /** Whether Paymob shows the money as refunded. A successful refund sets it. */
    public boolean refunded;
    public int transactionStatus;
    /** Runs while Paymob is working on a new payment. */
    public Runnable whileStarting;
    public String lastOrderId;

    public FakePaymob() {
        try {
            server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        } catch (IOException ex) {
            throw new IllegalStateException(ex);
        }
        server.setExecutor(Executors.newCachedThreadPool(task -> {
            Thread thread = new Thread(task);
            thread.setDaemon(true);
            return thread;
        }));
        server.createContext("/v1/intention/", exchange -> {
            receive(exchange);
            whileStarting.run();
            lastOrderId = String.valueOf(newId());
            answer(exchange, startStatus, startAnswer != null ? startAnswer
                    : "{\"intention_order_id\":%s,\"client_secret\":\"the-client-secret\"}".formatted(lastOrderId));
        });
        server.createContext("/api/auth/tokens", exchange -> {
            receive(exchange);
            answer(exchange, loginStatus, "{\"token\":\"the-token\"}");
        });
        server.createContext("/api/ecommerce/orders/transaction_inquiry", exchange -> {
            receive(exchange);
            answer(exchange, lookupStatus, lookupAnswer);
        });
        server.createContext("/api/acceptance/transactions/", exchange -> {
            receive(exchange);
            String path = exchange.getRequestURI().getPath();
            answer(exchange, transactionStatus, "{\"id\":%s,\"amount_cents\":2000,\"is_refunded\":%s}"
                    .formatted(path.substring(path.lastIndexOf('/') + 1), refunded));
        });
        server.createContext("/api/acceptance/void_refund/refund", exchange -> {
            receive(exchange);
            refunded = refunded || refundAnswer == null;
            answer(exchange, refundStatus, refundAnswer != null ? refundAnswer
                    : "{\"id\":%d,\"success\":true,\"pending\":false}".formatted(newId()));
        });
        reset();
        server.start();
    }

    public final void reset() {
        requests.clear();
        startStatus = 201;
        startAnswer = null;
        lookupStatus = 404;
        lookupAnswer = "{}";
        loginStatus = 201;
        refundStatus = 201;
        refundAnswer = null;
        refunded = false;
        transactionStatus = 200;
        whileStarting = () -> {
        };
    }

    public void stop() {
        server.stop(0);
    }

    public String address() {
        return "http://localhost:" + server.getAddress().getPort();
    }

    public static long newId() {
        return IDS.incrementAndGet();
    }

    /** One of Paymob's transactions: a successful card payment. Tests change the fields they care about. */
    public static com.fasterxml.jackson.databind.node.ObjectNode transaction(String orderId, long cents) {
        try {
            return (com.fasterxml.jackson.databind.node.ObjectNode) JSON.readTree("""
                    {"id":%d,"pending":false,"amount_cents":%d,"success":true,"is_auth":false,"is_capture":false,
                     "is_standalone_payment":true,"is_voided":false,"is_refunded":false,"is_3d_secure":true,
                     "integration_id":%d,"has_parent_transaction":false,"created_at":"2026-12-29T12:00:00.123456",
                     "currency":"EGP","error_occured":false,"owner":4705,
                     "order":{"id":%s,"merchant_order_id":"inv-x"},
                     "source_data":{"pan":"2346","type":"card","sub_type":"MasterCard"}}"""
                    .formatted(newId(), cents, CARD, orderId));
        } catch (IOException ex) {
            throw new IllegalStateException(ex);
        }
    }

    public static String signature(JsonNode transaction) {
        return PaymobCallbacks.sign(PaymobCallbacks.signedText(transaction, ""), HMAC_SECRET);
    }

    private synchronized void receive(HttpExchange exchange) throws IOException {
        requests.add(new Request(exchange.getRequestURI().getPath(),
                exchange.getRequestHeaders().getFirst("Authorization"), JSON.readTree(exchange.getRequestBody().readAllBytes())));
    }

    private static void answer(HttpExchange exchange, int status, String answer) throws IOException {
        byte[] body = answer.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, body.length);
        exchange.getResponseBody().write(body);
        exchange.close();
    }
}
