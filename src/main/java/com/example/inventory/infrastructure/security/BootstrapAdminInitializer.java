package com.example.inventory.infrastructure.security;

import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import jakarta.validation.Validator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import com.example.inventory.infrastructure.persistence.jpa.AccountJpaEntity;
import com.example.inventory.infrastructure.persistence.jpa.AccountJpaEntityRepository;
import com.example.inventory.web.dto.RegisterRequest;

/**
 * Creates the first admin on a real server from BOOTSTRAP_ADMIN_* settings, because registration only
 * creates customers. Does nothing once any admin exists. Wrong settings stop the startup.
 */
@Component
@Profile("!(" + DevelopmentProfiles.EXPRESSION + ")")
public class BootstrapAdminInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(BootstrapAdminInitializer.class);

    private final AccountJpaEntityRepository accountRepository;
    private final UserRegistry userRegistry;
    private final PasswordEncoder passwordEncoder;
    private final Validator validator;
    private final String username;
    private final String email;
    private final String password;

    public BootstrapAdminInitializer(AccountJpaEntityRepository accountRepository, UserRegistry userRegistry,
            PasswordEncoder passwordEncoder, Validator validator,
            @Value("${security.bootstrap-admin.username:}") String username,
            @Value("${security.bootstrap-admin.email:}") String email,
            @Value("${security.bootstrap-admin.password:}") String password) {
        this.accountRepository = accountRepository;
        this.userRegistry = userRegistry;
        this.passwordEncoder = passwordEncoder;
        this.validator = validator;
        this.username = username;
        this.email = email;
        this.password = password;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (accountRepository.existsAdmin()) {
            if (!username.isBlank()) {
                log.warn("BOOTSTRAP_ADMIN_* is set but ignored, because an admin account already exists.");
            }
            return;
        }
        if (Stream.of(username, email, password).allMatch(String::isBlank)) {
            log.warn("There is no admin account. Set BOOTSTRAP_ADMIN_USERNAME, BOOTSTRAP_ADMIN_EMAIL and "
                    + "BOOTSTRAP_ADMIN_PASSWORD and restart to create the first one.");
            return;
        }
        if (Stream.of(username, email, password).anyMatch(String::isBlank)) {
            throw new IllegalStateException("Cannot create the first admin: set all of BOOTSTRAP_ADMIN_USERNAME, "
                    + "BOOTSTRAP_ADMIN_EMAIL and BOOTSTRAP_ADMIN_PASSWORD, or none of them.");
        }
        requireRegistrationRules();
        if (userRegistry.existsByUsernameOrEmail(username, email)) {
            throw new IllegalStateException("Cannot create the first admin: the username or email is already "
                    + "registered or reserved. Choose another one.");
        }
        accountRepository.save(new AccountJpaEntity(UUID.randomUUID().toString(), username, email,
                passwordEncoder.encode(password), List.of("ADMIN")));
        log.info("Created the first admin account '{}'. BOOTSTRAP_ADMIN_* can now be removed.", username);
    }

    /** Same rules as self-registration. Messages name the field and never repeat the value. */
    private void requireRegistrationRules() {
        String problems = validator.validate(new RegisterRequest(username, email, password)).stream()
                .map(violation -> violation.getPropertyPath() + ": " + violation.getMessage())
                .sorted()
                .collect(Collectors.joining("; "));
        if (!problems.isEmpty()) {
            throw new IllegalStateException("Cannot create the first admin: " + problems);
        }
    }
}
