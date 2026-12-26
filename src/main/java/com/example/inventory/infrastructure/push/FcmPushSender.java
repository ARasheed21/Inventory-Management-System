package com.example.inventory.infrastructure.push;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/** Sends through Firebase Cloud Messaging (HTTP v1). The payload is described in contracts/push/notifications.md. */
class FcmPushSender implements PushSender {

    private static final Logger log = LoggerFactory.getLogger(FcmPushSender.class);
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(10);
    /** What Google asks for when it has had too many messages and does not say how long to wait. */
    private static final Duration PAUSE_WHEN_TOO_MANY = Duration.ofMinutes(1);
    /** The app creates this channel, and customers can turn it off in the settings of their phone. */
    private static final String CHANNEL = "order_updates";

    private final URI address;
    private final AccessTokens accessTokens;
    private final RestClient http;
    private final ObjectMapper json = new ObjectMapper();

    FcmPushSender(URI address, AccessTokens accessTokens) {
        this.address = address;
        this.accessTokens = accessTokens;
        JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build());
        requests.setReadTimeout(READ_TIMEOUT);
        this.http = RestClient.builder().requestFactory(requests).build();
    }

    @Override
    public Result send(WaitingMessage message) {
        try {
            String token = accessTokens.current();
            return http.post().uri(address)
                    .headers(headers -> headers.setBearerAuth(token))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("message", payload(message)))
                    .exchange((request, response) -> read(response));
        } catch (IOException | ResourceAccessException ex) {
            log.warn("Could not reach Google for a push message: {}", ex.getMessage());
            return Result.busy(Duration.ZERO);
        }
    }

    private static Map<String, Object> payload(WaitingMessage message) {
        PushMessageType type = message.type();
        long secondsLeft = Math.max(0, Duration.between(Instant.now(), message.expiresAt()).toSeconds());
        return Map.of(
                "fid", message.installationId(),
                "notification", Map.of("title", type.title(), "body", type.text()),
                "data", Map.of("type", type.name(), "orderId", message.orderId()),
                "android", Map.of(
                        "priority", "HIGH",
                        "ttl", secondsLeft + "s",
                        "notification", Map.of("tag", message.orderId(), "channelId", CHANNEL)));
    }

    private Result read(ClientHttpResponse response) throws IOException {
        HttpStatusCode status = response.getStatusCode();
        if (status.is2xxSuccessful()) {
            return Result.of(Outcome.SENT);
        }
        String error = errorCode(response);
        if (status.value() == 404 && error.equals("UNREGISTERED")) {
            return Result.of(Outcome.PHONE_GONE);
        }
        if (status.value() == 400 || error.equals("SENDER_ID_MISMATCH")) {
            log.error("Google refused a push message for good: {} {}", status.value(), error);
            return Result.of(Outcome.REFUSED);
        }
        if (status.value() == 429 || status.is5xxServerError()) {
            log.warn("Google cannot take push messages now: {} {}", status.value(), error);
        } else {
            log.error("Google does not accept this server: {} {}. Check the key and the project", status.value(),
                    error);
        }
        return Result.busy(requestedPause(response));
    }

    /** Google's own name for the problem, or nothing when something else answered. */
    private String errorCode(ClientHttpResponse response) throws IOException {
        try {
            for (JsonNode detail : json.readTree(response.getBody()).path("error").path("details")) {
                if (detail.hasNonNull("errorCode")) {
                    return detail.get("errorCode").asText();
                }
            }
        } catch (JsonProcessingException ex) {
            log.debug("The answer is not from Google");
        }
        return "";
    }

    private static Duration requestedPause(ClientHttpResponse response) throws IOException {
        String seconds = response.getHeaders().getFirst(HttpHeaders.RETRY_AFTER);
        if (seconds != null && seconds.matches("\\d{1,9}")) {
            return Duration.ofSeconds(Long.parseLong(seconds));
        }
        return response.getStatusCode().value() == 429 ? PAUSE_WHEN_TOO_MANY : Duration.ZERO;
    }

    /** Proves to Google who is sending. */
    interface AccessTokens {

        String current() throws IOException;
    }
}
