package com.example.inventory.infrastructure.persistence.jpa;

import java.util.ArrayList;
import java.util.List;

import com.example.inventory.domain.entities.Order;
import com.example.inventory.domain.valueobjects.Money;
import com.example.inventory.domain.valueobjects.OrderItem;
import com.example.inventory.domain.valueobjects.OrderStatus;
import com.example.inventory.domain.valueobjects.SKU;

public class OrderJpaMapper {

    public OrderJpaEntity toEntity(Order order) {
        OrderJpaEntity entity = new OrderJpaEntity(order.getId(), order.getCustomerId(), order.getStatus().name(),
                order.getTotalAmount(), order.getCurrency(), order.getCreatedAt(), order.getUpdatedAt(),
                order.getReservedUntil(), new AddressJpaEmbeddable(order.getShippingAddress()));

        List<OrderItemJpaEntity> itemEntities = new ArrayList<>();
        for (OrderItem item : order.getItems()) {
            itemEntities.add(new OrderItemJpaEntity(entity, item.productId(), item.productName(), item.quantity(),
                    item.unitPrice().amount(), item.sku().value()));
        }
        entity.setItems(itemEntities);
        return entity;
    }

    public Order toDomain(OrderJpaEntity entity) {
        List<OrderItem> items = entity.getItems().stream()
                .map(item -> new OrderItem(item.getProductId(), item.getProductName(), item.getQuantity(),
                        Money.of(item.getUnitPrice().toPlainString(), entity.getCurrency()), SKU.of(item.getSku())))
                .toList();

        return Order.restore(entity.getExternalId(), entity.getCustomerId(), items,
                entity.getShippingAddress().toDomain(),
                OrderStatus.valueOf(entity.getStatus()), entity.getCreatedAt(), entity.getUpdatedAt(),
                entity.getReservedUntil(), entity.getVersion());
    }
}
