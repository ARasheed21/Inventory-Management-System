package com.example.inventory.application.handlers;

import java.util.List;

import org.springframework.stereotype.Component;

import com.example.inventory.application.RetryingTransaction;
import com.example.inventory.application.commands.CheckOutCartCommand;
import com.example.inventory.application.dto.CreateOrderItemRequest;
import com.example.inventory.application.dto.CreateOrderRequest;
import com.example.inventory.application.dto.OrderResponse;
import com.example.inventory.domain.entities.CartItem;
import com.example.inventory.domain.repositories.CartRepository;

/**
 * Turns the whole cart into one order and empties it, or changes nothing. The cart is locked first, so a second
 * checkout waits and then finds it empty: sending the request again cannot order twice.
 */
@Component
public class CheckOutCartCommandHandler {

    private final CartRepository cartRepository;
    private final PlaceOrderCommandHandler orders;
    private final RetryingTransaction transaction;

    public CheckOutCartCommandHandler(CartRepository cartRepository, PlaceOrderCommandHandler orders,
            RetryingTransaction transaction) {
        this.cartRepository = cartRepository;
        this.orders = orders;
        this.transaction = transaction;
    }

    public OrderResponse handle(CheckOutCartCommand command) {
        return transaction.execute(() -> checkOut(command));
    }

    private OrderResponse checkOut(CheckOutCartCommand command) {
        List<CartItem> cart = cartRepository.findByCustomerIdForUpdate(command.customerId());
        if (cart.isEmpty()) {
            throw new IllegalStateException("The cart is empty");
        }
        OrderResponse order = orders.place(new CreateOrderRequest(command.customerId(),
                cart.stream().map(item -> new CreateOrderItemRequest(item.productId(), item.quantity())).toList(),
                command.shippingAddress()));
        cart.forEach(item -> cartRepository.deleteById(item.id()));
        return order;
    }
}
