package com.example.inventory.infrastructure.payments;

import java.net.URI;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Has no readable text of its own, so that no key can end up in a log. */
@ConfigurationProperties("payments.paymob")
record PaymobSettings(URI baseUrl, String secretKey, String publicKey, String apiKey, String hmacSecret,
        String cardIntegrationId, String walletIntegrationId, String callbackUrl) {

    private static final String WALLET = "PAYMOB_WALLET_INTEGRATION_ID";

    boolean isEmpty() {
        return all().values().stream().allMatch(PaymobSettings::isBlank);
    }

    /** Checks everything at the start, because a mistake would otherwise show only when a customer pays. */
    void validate() {
        if (!missing().isEmpty()) {
            throw new IllegalStateException("Paymob needs all of its settings. Missing: "
                    + String.join(", ", missing()));
        }
        if (!cardIntegrationId.matches("\\d{1,18}") || takesWallets() && !walletIntegrationId.matches("\\d{1,18}")) {
            throw new IllegalStateException("The integration ids of Paymob are numbers");
        }
        if (!callbackUrl.startsWith("https://")) {
            throw new IllegalStateException("PAYMOB_CALLBACK_URL must start with https://");
        }
    }

    List<Long> integrationIds() {
        Long card = Long.valueOf(cardIntegrationId);
        return takesWallets() ? List.of(card, Long.valueOf(walletIntegrationId)) : List.of(card);
    }

    /** Without the id of a wallet method, customers can pay by card only. */
    private boolean takesWallets() {
        return !isBlank(walletIntegrationId);
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private List<String> missing() {
        return all().entrySet().stream()
                .filter(setting -> isBlank(setting.getValue()) && !WALLET.equals(setting.getKey()))
                .map(Map.Entry::getKey)
                .toList();
    }

    private Map<String, String> all() {
        Map<String, String> settings = new LinkedHashMap<>();
        settings.put("PAYMOB_SECRET_KEY", secretKey);
        settings.put("PAYMOB_PUBLIC_KEY", publicKey);
        settings.put("PAYMOB_API_KEY", apiKey);
        settings.put("PAYMOB_HMAC_SECRET", hmacSecret);
        settings.put("PAYMOB_CARD_INTEGRATION_ID", cardIntegrationId);
        settings.put(WALLET, walletIntegrationId);
        settings.put("PAYMOB_CALLBACK_URL", callbackUrl);
        return settings;
    }

    @Override
    public String toString() {
        return "PaymobSettings[hidden]";
    }
}
