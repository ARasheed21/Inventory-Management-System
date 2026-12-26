package com.example.inventory.infrastructure.push;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.example.inventory.infrastructure.push.PushSender.Outcome;
import com.example.inventory.infrastructure.push.PushSender.Result;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;

/** Talks to a stand-in for Google, which answers like the real one is documented to. */
class FcmPushSenderTest {

    private HttpServer google;
    private int status = 200;
    private String answer = "{\"name\":\"projects/shop/messages/1\"}";
    private String retryAfter;

    private String receivedAuthorization;
    private String receivedContentType;
    private JsonNode received;

    @BeforeEach
    void startGoogle() throws IOException {
        google = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        google.createContext("/send", exchange -> {
            receivedAuthorization = exchange.getRequestHeaders().getFirst("Authorization");
            receivedContentType = exchange.getRequestHeaders().getFirst("Content-Type");
            received = new ObjectMapper().readTree(exchange.getRequestBody());
            if (retryAfter != null) {
                exchange.getResponseHeaders().add("Retry-After", retryAfter);
            }
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            byte[] body = answer.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        google.start();
    }

    @AfterEach
    void stopGoogle() {
        google.stop(0);
    }

    @Test
    void theMessageSaysWhatHappenedAndToWhichOrder() throws IOException {
        assertThat(send()).isEqualTo(Result.of(Outcome.SENT));

        assertThat(receivedAuthorization).isEqualTo("Bearer the-token");
        assertThat(receivedContentType).startsWith("application/json");
        JsonNode message = received.get("message");
        assertThat(message.get("fid").asText()).isEqualTo("the-phone");
        assertThat(message.get("notification"))
                .isEqualTo(json("{\"title\":\"Your order is on its way\",\"body\":\"Tap to see the order.\"}"));
        assertThat(message.get("data"))
                .isEqualTo(json("{\"type\":\"ORDER_SHIPPED\",\"orderId\":\"order-1\"}"));
    }

    /** A later message about the same order takes the place of the earlier one, and none arrives when it is too late. */
    @Test
    void thePhoneShowsOneCurrentMessageForEachOrder() throws IOException {
        send();

        JsonNode android = received.get("message").get("android");
        assertThat(android.get("priority").asText()).isEqualTo("HIGH");
        assertThat(android.get("notification"))
                .isEqualTo(json("{\"tag\":\"order-1\",\"channelId\":\"order_updates\"}"));
        assertThat(android.get("ttl").asText()).matches("\\d+s");
        assertThat(Integer.parseInt(android.get("ttl").asText().replace("s", ""))).isBetween(280, 300);
    }

    @ParameterizedTest
    @CsvSource({
            "404, UNREGISTERED, PHONE_GONE",
            "400, INVALID_ARGUMENT, REFUSED",
            "403, SENDER_ID_MISMATCH, REFUSED",
            // The key or the project is wrong, which is not the fault of the message
            "404, , BUSY",
            "403, , BUSY",
            "401, , BUSY",
            "429, QUOTA_EXCEEDED, BUSY",
            "500, INTERNAL, BUSY",
            "503, UNAVAILABLE, BUSY" })
    void eachErrorOfGoogleHasItsOwnConsequence(int errorStatus, String errorCode, Outcome expected) {
        status = errorStatus;
        answer = error(errorCode);

        assertThat(send().outcome()).isEqualTo(expected);
    }

    @Test
    void googleSaysHowLongToWait() {
        status = 503;
        answer = error("UNAVAILABLE");
        retryAfter = "120";

        assertThat(send()).isEqualTo(Result.busy(Duration.ofSeconds(120)));
    }

    @Test
    void tooManyMessagesMeanAMinuteWithoutAny() {
        status = 429;
        answer = error("QUOTA_EXCEEDED");

        assertThat(send()).isEqualTo(Result.busy(Duration.ofMinutes(1)));
    }

    @Test
    void anAnswerThatIsNotFromGoogleIsNotTrusted() {
        status = 502;
        answer = "<html>Bad gateway</html>";
        retryAfter = "Fri, 31 Dec 1999 23:59:59 GMT";

        assertThat(send()).isEqualTo(Result.busy(Duration.ZERO));
    }

    @Test
    void whenGoogleCannotBeReachedTheMessageWaits() {
        google.stop(0);

        assertThat(send()).isEqualTo(Result.busy(Duration.ZERO));
    }

    @Test
    void whenThereIsNoTokenTheMessageWaits() {
        PushSender sender = new FcmPushSender(address(), () -> {
            throw new IOException("Google does not know this key");
        });

        assertThat(sender.send(message())).isEqualTo(Result.busy(Duration.ZERO));
        assertThat(received).isNull();
    }

    private Result send() {
        return new FcmPushSender(address(), () -> "the-token").send(message());
    }

    private URI address() {
        return URI.create("http://localhost:" + google.getAddress().getPort() + "/send");
    }

    private static WaitingMessage message() {
        return new WaitingMessage(1, "login", "the-phone", "order-1", PushMessageType.ORDER_SHIPPED,
                Instant.now().plus(Duration.ofMinutes(5)));
    }

    private static JsonNode json(String text) throws IOException {
        return new ObjectMapper().readTree(text);
    }

    private static String error(String errorCode) {
        String details = errorCode == null ? "" : """
                {"@type":"type.googleapis.com/google.firebase.fcm.v1.FcmError","errorCode":"%s"}""".formatted(errorCode);
        return "{\"error\":{\"code\":0,\"message\":\"x\",\"status\":\"y\",\"details\":[%s]}}".formatted(details);
    }
}
