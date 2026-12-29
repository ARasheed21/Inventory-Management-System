package com.example.inventory.application.dto;

import java.util.List;

import com.example.inventory.domain.entities.Payment;
import com.example.inventory.domain.valueobjects.PaymentTransaction;

/** One time that a customer started to pay for an order, and what happened then. */
public record OrderPayment(Payment payment, List<PaymentTransaction> transactions) {
}
