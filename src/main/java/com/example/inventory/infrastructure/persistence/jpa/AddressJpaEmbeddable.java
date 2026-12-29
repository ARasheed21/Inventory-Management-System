package com.example.inventory.infrastructure.persistence.jpa;

import com.example.inventory.domain.valueobjects.Address;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

@Embeddable
public class AddressJpaEmbeddable {

    @Column(name = "shipping_street", nullable = false)
    private String street;

    @Column(name = "shipping_city", nullable = false)
    private String city;

    @Column(name = "shipping_state")
    private String state;

    @Column(name = "shipping_postal_code")
    private String postalCode;

    @Column(name = "shipping_country", nullable = false)
    private String country;

    @Column(name = "shipping_recipient_name")
    private String recipientName;

    @Column(name = "shipping_phone")
    private String phone;

    protected AddressJpaEmbeddable() {
    }

    public AddressJpaEmbeddable(Address address) {
        this.street = address.street();
        this.city = address.city();
        this.state = address.state();
        this.postalCode = address.postalCode();
        this.country = address.country();
        this.recipientName = address.recipientName();
        this.phone = address.phone();
    }

    public Address toDomain() {
        return new Address(street, city, state, postalCode, country, recipientName, phone);
    }
}
