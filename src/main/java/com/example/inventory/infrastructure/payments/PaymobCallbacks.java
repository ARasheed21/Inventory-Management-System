package com.example.inventory.infrastructure.payments;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import com.example.inventory.application.ports.PaymentGateway.GatewayTransaction;
import com.fasterxml.jackson.databind.JsonNode;

/**
 * Tells Paymob's messages from forged ones. Paymob signs 20 of the fields with a secret that only it and we know.
 * Our own reference is not among them, so nothing here may rely on it.
 */
public class PaymobCallbacks {

    /** Paymob's order, as documented. */
    private static final List<String> SIGNED_FIELDS = List.of("/amount_cents", "/created_at", "/currency",
            "/error_occured", "/has_parent_transaction", "/id", "/integration_id", "/is_3d_secure", "/is_auth",
            "/is_capture", "/is_refunded", "/is_standalone_payment", "/is_voided", "/order/id", "/owner", "/pending",
            "/source_data/pan", "/source_data/sub_type", "/source_data/type", "/success");

    /** Paymob does not document how it signs an empty field, which wallets can have. */
    private static final List<String> WAYS_TO_WRITE_NOTHING = List.of("", "None", "null");

    private final PaymobSettings settings;

    PaymobCallbacks(PaymobSettings settings) {
        this.settings = settings;
    }

    /** Without a secret, as on a development machine, no message is genuine. */
    public boolean isGenuine(JsonNode message, String signature) {
        String secret = settings.hmacSecret();
        if (secret == null || secret.isBlank() || signature == null) {
            return false;
        }
        byte[] received = signature.getBytes(StandardCharsets.UTF_8);
        return WAYS_TO_WRITE_NOTHING.stream()
                .map(nothing -> sign(signedText(message.path("obj"), nothing), secret))
                .anyMatch(expected -> MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), received));
    }

    /** Empty when the message is about something else than a finished payment. Check that it is genuine first. */
    public Optional<GatewayTransaction> read(JsonNode message) {
        return PaymobTransactions.read(message.path("obj"), settings);
    }

    static String signedText(JsonNode transaction, String nothing) {
        return SIGNED_FIELDS.stream()
                .map(transaction::at)
                .map(value -> value.isNull() || value.isMissingNode() ? nothing : value.asText())
                .collect(Collectors.joining());
    }

    static String sign(String text, String secret) {
        try {
            Mac mac = Mac.getInstance("HmacSHA512");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA512"));
            return HexFormat.of().formatHex(mac.doFinal(text.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("This Java cannot check signatures", ex);
        }
    }
}
