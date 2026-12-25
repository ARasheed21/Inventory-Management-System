package com.example.inventory.infrastructure.security;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import com.example.inventory.infrastructure.persistence.jpa.AccountJpaEntity;
import com.example.inventory.infrastructure.persistence.jpa.AccountJpaEntityRepository;

/** Creates the well-known demo logins (password = username) when there are no accounts yet. */
@Component
@Profile(DevelopmentProfiles.EXPRESSION)
public class DevelopmentAccountSeeder implements ApplicationRunner {

    /** Demo username, which is also its password, to role. */
    static final Map<String, String> DEMO_ROLES = Map.of(
            "admin", "ADMIN",
            "warehouse", "WAREHOUSE",
            "customer", "CUSTOMER");

    private final AccountJpaEntityRepository accountRepository;
    private final PasswordEncoder passwordEncoder;

    public DevelopmentAccountSeeder(AccountJpaEntityRepository accountRepository, PasswordEncoder passwordEncoder) {
        this.accountRepository = accountRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (accountRepository.count() > 0) {
            return;
        }
        DEMO_ROLES.forEach(this::seed);
    }

    private void seed(String username, String role) {
        accountRepository.save(new AccountJpaEntity(UUID.randomUUID().toString(), username,
                username + "@example.com", passwordEncoder.encode(username), List.of(role)));
    }
}
