package com.example.inventory.web.mapper;

import org.springframework.stereotype.Component;

import com.example.inventory.application.commands.CheckOutCartCommand;
import com.example.inventory.application.commands.PlaceOrderCommand;
import com.example.inventory.application.dto.CreateOrderItemRequest;
import com.example.inventory.application.dto.OrderPage;
import com.example.inventory.application.dto.OrderTimelineEntry;
import com.example.inventory.domain.valueobjects.Address;
import com.example.inventory.web.dto.CheckoutRequest;
import com.example.inventory.web.dto.CreateOrderRequest;
import com.example.inventory.web.dto.OrderItemResponse;
import com.example.inventory.web.dto.OrderListResponse;
import com.example.inventory.web.dto.OrderResponse;
import com.example.inventory.web.dto.OrderTimelineEntryResponse;
import com.example.inventory.web.dto.ShippingAddress;
import com.example.inventory.web.dto.ShippingAddressRequest;

@Component
public class OrderMapper {

    public PlaceOrderCommand toPlaceOrderCommand(CreateOrderRequest request) {
        return new PlaceOrderCommand(new com.example.inventory.application.dto.CreateOrderRequest(
                request.customerId(),
                request.items().stream()
                        .map(item -> new CreateOrderItemRequest(item.productId(), item.quantity()))
                        .toList(),
                toAddress(request.shippingAddress())));
    }

    public CheckOutCartCommand toCheckOutCartCommand(String customerId, CheckoutRequest request) {
        return new CheckOutCartCommand(customerId, toAddress(request.shippingAddress()));
    }

    public OrderResponse toWebResponse(com.example.inventory.application.dto.OrderResponse response) {
        return new OrderResponse(
                response.id(),
                response.customerId(),
                response.status(),
                response.totalAmount(),
                response.currency(),
                response.createdAt(),
                response.reservedUntil(),
                reservationSecondsRemaining(response.status(), response.reservedUntil()),
                toWebAddress(response.shippingAddress()),
                response.items().stream()
                        .map(item -> new OrderItemResponse(item.productId(), item.productName(), item.sku().value(),
                                item.quantity(), item.unitPrice().amount()))
                        .toList());
    }

    public OrderListResponse toWebPage(OrderPage page) {
        return new OrderListResponse(page.content().stream().map(this::toWebResponse).toList(), page.total(),
                page.page(), page.size());
    }

    public OrderTimelineEntryResponse toWebTimelineEntry(OrderTimelineEntry entry) {
        return new OrderTimelineEntryResponse(entry.status().name(), entry.at());
    }

    private static Address toAddress(ShippingAddressRequest address) {
        return new Address(address.street(), address.city(), address.state(), address.postalCode(),
                address.country(), address.recipientName(), address.phone());
    }

    private static ShippingAddress toWebAddress(Address address) {
        return new ShippingAddress(address.street(), address.city(), address.state(), address.postalCode(),
                address.country(), address.recipientName(), address.phone());
    }

    private long reservationSecondsRemaining(String status, java.time.Instant reservedUntil) {
        if (!"PENDING".equals(status) || reservedUntil == null) {
            return 0;
        }
        long seconds = java.time.Duration.between(java.time.Instant.now(), reservedUntil).getSeconds();
        return Math.max(0, seconds);
    }
}
