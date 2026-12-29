package com.example.inventory.web.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import com.example.inventory.application.dto.OrderPayment;
import com.example.inventory.domain.entities.Payment;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "OrderPaymentResponse", description = "One time that the customer started to pay for an order")
public record OrderPaymentResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Our identifier of the payment. At Paymob, the reference is inv- and this") String id,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "STARTED: no money arrived yet. SUCCEEDED: money arrived, which does not mean that it paid for the order. ABANDONED: no money arrived within a day") Payment.Status status,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "What the customer was asked to pay", example = "25.00") BigDecimal amount,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Currency code", example = "EGP") String currency,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "When the customer started to pay") Instant startedAt,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Every finished try with a card or wallet, oldest first") List<PaymentTransactionResponse> transactions) {

    public static OrderPaymentResponse of(OrderPayment details) {
        Payment payment = details.payment();
        return new OrderPaymentResponse(payment.getId(), payment.getStatus(), payment.getAmount().amount(),
                payment.getAmount().currency(), payment.getCreatedAt(),
                details.transactions().stream().map(PaymentTransactionResponse::of).toList());
    }
}
