package com.example.inventory.application.ports;

import java.util.Optional;

public interface CustomerEmails {

    /** Empty when the customer has no account, which happens for orders that an admin placed. */
    Optional<String> of(String customerId);
}
