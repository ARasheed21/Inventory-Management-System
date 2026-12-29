package com.example.inventory.infrastructure.security;

import java.util.Optional;

import org.springframework.stereotype.Component;

import com.example.inventory.application.ports.CustomerEmails;
import com.example.inventory.infrastructure.security.UserRegistry.RegisteredUser;

@Component
class AccountEmails implements CustomerEmails {

    private final UserRegistry users;

    AccountEmails(UserRegistry users) {
        this.users = users;
    }

    @Override
    public Optional<String> of(String customerId) {
        return users.findByUsername(customerId).map(RegisteredUser::email);
    }
}
