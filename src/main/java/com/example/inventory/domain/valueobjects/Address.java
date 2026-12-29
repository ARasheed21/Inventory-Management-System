package com.example.inventory.domain.valueobjects;

/** The recipient's name and phone are missing on orders from before they were asked for. */
public record Address(String street, String city, String state, String postalCode, String country,
        String recipientName, String phone) {

    public Address {
        if (street == null || street.isBlank()) {
            throw new IllegalArgumentException("Street is required");
        }
        if (city == null || city.isBlank()) {
            throw new IllegalArgumentException("City is required");
        }
        if (country == null || country.isBlank()) {
            throw new IllegalArgumentException("Country is required");
        }
    }
}
