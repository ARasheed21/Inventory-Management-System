package com.example.inventory.application.handlers;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.example.inventory.application.ResourceNotFoundException;
import com.example.inventory.application.dto.OrderPayment;
import com.example.inventory.application.queries.GetOrderPaymentsQuery;
import com.example.inventory.domain.repositories.OrderRepository;
import com.example.inventory.domain.repositories.PaymentRepository;
import com.example.inventory.domain.valueobjects.PaymentTransaction;

/** For admins only, so it finds the orders of all customers. */
@Component
public class GetOrderPaymentsQueryHandler {

    private final OrderRepository orderRepository;
    private final PaymentRepository paymentRepository;

    public GetOrderPaymentsQueryHandler(OrderRepository orderRepository, PaymentRepository paymentRepository) {
        this.orderRepository = orderRepository;
        this.paymentRepository = paymentRepository;
    }

    @Transactional(readOnly = true)
    public List<OrderPayment> handle(GetOrderPaymentsQuery query) {
        String orderId = query.orderId();
        if (orderRepository.findById(orderId).isEmpty()) {
            throw new ResourceNotFoundException("Order not found: " + orderId);
        }
        Map<String, List<PaymentTransaction>> transactions = paymentRepository.findTransactionsOfOrder(orderId)
                .stream().collect(Collectors.groupingBy(PaymentTransaction::paymentId));
        return paymentRepository.findByOrderId(orderId).stream()
                .map(payment -> new OrderPayment(payment, transactions.getOrDefault(payment.getId(), List.of())))
                .toList();
    }
}
