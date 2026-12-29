package com.example.inventory.infrastructure.payments;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.http.HttpClient;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.MissingResourceException;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import com.example.inventory.application.PaymentUnavailableException;
import com.example.inventory.application.ports.PaymentGateway;
import com.example.inventory.domain.valueobjects.Address;
import com.example.inventory.domain.valueobjects.Money;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/** Paymob in Egypt, through its Intention API. Its answers can hold keys and customer data, so they are never logged. */
class PaymobPaymentGateway implements PaymentGateway {

    private static final Logger log = LoggerFactory.getLogger(PaymobPaymentGateway.class);

    static final String PROVIDER = "PAYMOB";
    /** Keeps our payments apart from those of other projects with the same Paymob account. */
    private static final String REFERENCE_PREFIX = "inv-";
    private static final String CURRENCY = "EGP";
    private static final String LAST_PAGE = "/api/acceptance/post_pay";
    private static final int LONGEST_NAME = 50;
    private static final int TIMED_OUT = 408;
    /** Paymob wants a value for these, even when we have none. */
    private static final String UNKNOWN = "NA";
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(15);

    private final PaymobSettings settings;
    private final RestClient http;
    private final ObjectMapper json = new ObjectMapper();

    PaymobPaymentGateway(PaymobSettings settings) {
        this.settings = settings;
        JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build());
        requests.setReadTimeout(READ_TIMEOUT);
        this.http = RestClient.builder().requestFactory(requests).build();
    }

    @Override
    public boolean takesRealPayments() {
        return true;
    }

    @Override
    public StartedPayment start(PaymentRequest request) {
        Map<String, Object> intention = new LinkedHashMap<>();
        intention.put("amount", cents(request.amount()));
        intention.put("currency", CURRENCY);
        intention.put("payment_methods", settings.integrationIds());
        intention.put("billing_data", billingData(request));
        intention.put("special_reference", REFERENCE_PREFIX + request.reference());
        intention.put("expiration", Math.max(1, Duration.between(Instant.now(), request.expiresAt()).toSeconds()));
        // Always sent, because the account's own address can belong to another project
        intention.put("notification_url", settings.callbackUrl());
        // The checkout in the app closes and reports a result only when it sees this page
        intention.put("redirection_url", settings.baseUrl() + LAST_PAGE);

        Answer answer = post("/v1/intention/", "Token " + settings.secretKey(), intention);
        String orderId = answer.body().path("intention_order_id").asText();
        String clientSecret = answer.body().path("client_secret").asText();
        if (!answer.isSuccess() || orderId.isBlank() || clientSecret.isBlank()) {
            throw new PaymentUnavailableException("Paymob did not start a payment: HTTP " + answer.status());
        }
        return new StartedPayment(PROVIDER, orderId, settings.publicKey(), clientSecret);
    }

    @Override
    public Optional<GatewayTransaction> findTransaction(String gatewayOrderId) {
        Answer answer = post("/api/ecommerce/orders/transaction_inquiry", null,
                Map.of("auth_token", logIn(), "order_id", gatewayOrderId));
        if (answer.status() == 404) {
            // Nobody tried to pay yet
            return Optional.empty();
        }
        if (!answer.isSuccess()) {
            throw new PaymentUnavailableException("Paymob did not look up a payment: HTTP " + answer.status());
        }
        return PaymobTransactions.read(answer.body(), settings)
                .filter(transaction -> transaction.gatewayOrderId().equals(gatewayOrderId));
    }

    @Override
    public RefundLookup lookUpRefund(String transactionId) {
        Answer answer = send(HttpMethod.GET, "/api/acceptance/transactions/" + transactionId, "Bearer " + logIn(),
                null);
        if (answer.status() == 404) {
            return RefundLookup.UNKNOWN_TRANSACTION;
        }
        // Paymob's documentation shows it both with and without the wrapping of a callback
        JsonNode transaction = answer.body().has("obj") ? answer.body().path("obj") : answer.body();
        if (!answer.isSuccess() || !transactionId.equals(transaction.path("id").asText())) {
            throw new PaymentUnavailableException("Paymob did not look up a transaction: HTTP " + answer.status());
        }
        return PaymobTransactions.isWhollyRefunded(transaction) ? RefundLookup.REFUNDED
                : RefundLookup.NOT_REFUNDED;
    }

    @Override
    public boolean refund(String transactionId, Money amount) {
        Answer answer = post("/api/acceptance/void_refund/refund", "Token " + settings.secretKey(),
                Map.of("transaction_id", Long.valueOf(transactionId), "amount_cents", amount.amount().movePointRight(2)
                        .longValueExact()));
        boolean refused = answer.status() >= 400 && answer.status() < 500 && answer.status() != TIMED_OUT
                || answer.isSuccess() && PaymobTransactions.isDeclined(answer.body());
        if (refused) {
            log.warn("Paymob refused to refund transaction {}: HTTP {}", transactionId, answer.status());
        }
        return !refused;
    }

    private String logIn() {
        Answer login = post("/api/auth/tokens", null, Map.of("api_key", settings.apiKey()));
        String token = login.body().path("token").asText();
        if (!login.isSuccess() || token.isBlank()) {
            throw new PaymentUnavailableException("Paymob does not accept the API key: HTTP " + login.status());
        }
        return token;
    }

    private static long cents(Money amount) {
        if (!CURRENCY.equals(amount.currency())) {
            throw new IllegalStateException("Only orders in " + CURRENCY + " can be paid, not in " + amount.currency());
        }
        BigDecimal cents = amount.amount().movePointRight(2).stripTrailingZeros();
        if (cents.signum() == 0 || cents.scale() > 0) {
            throw new IllegalStateException("This amount cannot be paid: " + amount);
        }
        return cents.longValueExact();
    }

    private static Map<String, String> billingData(PaymentRequest request) {
        Address address = request.address();
        if (address.recipientName() == null || address.phone() == null) {
            throw new IllegalStateException(
                    "The delivery address has no recipientName or phone, which are needed to pay");
        }
        String[] names = address.recipientName().strip().split("\\s+", 2);
        Map<String, String> data = new LinkedHashMap<>();
        data.put("first_name", shorten(names[0]));
        data.put("last_name", names.length == 2 ? shorten(names[1]) : UNKNOWN);
        data.put("phone_number", address.phone());
        data.put("email", request.email() == null ? UNKNOWN : request.email());
        data.put("street", address.street());
        data.put("city", address.city());
        data.put("state", address.state() == null ? UNKNOWN : address.state());
        data.put("country", threeLetters(address.country()));
        return data;
    }

    private static String shorten(String name) {
        return name.length() > LONGEST_NAME ? name.substring(0, LONGEST_NAME) : name;
    }

    private static String threeLetters(String country) {
        try {
            return Locale.of("", country).getISO3Country();
        } catch (MissingResourceException ex) {
            return UNKNOWN;
        }
    }

    private Answer post(String path, String authorization, Map<String, Object> body) {
        return send(HttpMethod.POST, path, authorization, body);
    }

    private Answer send(HttpMethod method, String path, String authorization, Map<String, Object> body) {
        try {
            RestClient.RequestBodySpec prepared = http.method(method).uri(settings.baseUrl() + path);
            if (body != null) {
                // As bytes, so that the request says how long it is
                prepared.contentType(MediaType.APPLICATION_JSON).body(json.writeValueAsBytes(body));
            }
            return prepared
                    .headers(headers -> {
                        if (authorization != null) {
                            headers.set(HttpHeaders.AUTHORIZATION, authorization);
                        }
                    })
                    .accept(MediaType.APPLICATION_JSON)
                    .exchange((request, response) -> new Answer(response.getStatusCode().value(),
                            read(response.getBody().readAllBytes())));
        } catch (IOException | ResourceAccessException ex) {
            throw new PaymentUnavailableException("Could not reach Paymob: " + ex.getClass().getSimpleName(), ex);
        }
    }

    /** Nothing when something else than Paymob answered. */
    private JsonNode read(byte[] body) throws IOException {
        try {
            JsonNode content = json.readTree(body);
            return content == null ? json.missingNode() : content;
        } catch (JsonProcessingException ex) {
            return json.missingNode();
        }
    }

    private record Answer(int status, JsonNode body) {

        boolean isSuccess() {
            return status >= 200 && status < 300;
        }
    }
}
