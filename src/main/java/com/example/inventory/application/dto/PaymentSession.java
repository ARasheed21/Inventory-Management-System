package com.example.inventory.application.dto;

public record PaymentSession(String provider, String publicKey, String clientSecret) {
}
