package com.example.inventory.infrastructure.events;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

import com.example.inventory.application.ports.DomainEventPublisher;
import com.example.inventory.domain.entities.Order;

@Component
public class SpringDomainEventPublisher implements DomainEventPublisher {

    private final ApplicationEventPublisher applicationEventPublisher;

    public SpringDomainEventPublisher(ApplicationEventPublisher applicationEventPublisher) {
        this.applicationEventPublisher = applicationEventPublisher;
    }

    @Override
    public void publishEventsOf(Order order) {
        order.getDomainEvents().forEach(applicationEventPublisher::publishEvent);
        order.clearDomainEvents();
    }
}
