package com.example.inventory.infrastructure.security;

import java.util.List;

import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import com.example.inventory.infrastructure.persistence.jpa.AccountJpaEntityRepository;

/**
 * Refuses to start a real server on a database that was once used for development and still accepts a
 * demo login. Runs before the web server opens its port.
 */
@Component
@Profile("!(" + DevelopmentProfiles.EXPRESSION + ")")
public class DemoAccountGuard implements SmartInitializingSingleton {

    private final AccountJpaEntityRepository accountRepository;
    private final PasswordEncoder passwordEncoder;

    public DemoAccountGuard(AccountJpaEntityRepository accountRepository, PasswordEncoder passwordEncoder) {
        this.accountRepository = accountRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public void afterSingletonsInstantiated() {
        List<String> open = DevelopmentAccountSeeder.DEMO_ROLES.keySet().stream()
                .filter(this::acceptsDemoPassword)
                .sorted()
                .map(username -> "'" + username + "'")
                .toList();
        if (!open.isEmpty()) {
            throw new IllegalStateException("Refusing to start: the database still has demo accounts with their "
                    + "well-known passwords: " + String.join(", ", open)
                    + ". Delete them from the accounts table, or use the dev profile on a development machine.");
        }
    }

    private boolean acceptsDemoPassword(String username) {
        return accountRepository.findByUsername(username)
                .filter(account -> passwordEncoder.matches(username, account.getPasswordHash()))
                .isPresent();
    }
}
