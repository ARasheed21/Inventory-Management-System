package com.example.inventory.infrastructure.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

import com.example.inventory.infrastructure.persistence.config.PersistenceConfig;
import com.example.inventory.infrastructure.persistence.jpa.AccountJpaEntity;
import com.example.inventory.infrastructure.persistence.jpa.AccountJpaEntityRepository;

@DataJpaTest
@Import(PersistenceConfig.class)
@ActiveProfiles("test")
class BootstrapAdminInitializerTest {

    private static final String PASSWORD = "s3cret-pass";

    @Autowired
    private AccountJpaEntityRepository accounts;

    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder();
    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    @BeforeEach
    void startWithoutAccounts() {
        accounts.deleteAllInBatch(); // at once, not after the inserts below
    }

    @Test
    void createsTheFirstAdmin() {
        start("owner", "owner@example.com", PASSWORD);

        AccountJpaEntity admin = accounts.findByUsername("owner").orElseThrow();
        assertThat(admin.getRoles()).containsExactly("ADMIN");
        assertThat(admin.getEmail()).isEqualTo("owner@example.com");
        assertThat(passwordEncoder.matches(PASSWORD, admin.getPasswordHash())).isTrue();
    }

    @Test
    void leavesAnExistingAdminAlone() {
        save("boss", "ADMIN");

        start("owner", "owner@example.com", PASSWORD);

        assertThat(accounts.findAll()).extracting(AccountJpaEntity::getUsername).containsExactly("boss");
    }

    @Test
    void createsAnAdminWhenOnlyCustomersExist() {
        save("alice", "CUSTOMER");

        start("owner", "owner@example.com", PASSWORD);

        assertThat(accounts.findByUsername("owner")).isPresent();
    }

    @Test
    void doesNothingWhenNotConfigured() {
        start("", "", "");

        assertThat(accounts.count()).isZero();
    }

    @Test
    void refusesPartialSettings() {
        assertThatThrownBy(() -> start("owner", "", PASSWORD))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("BOOTSTRAP_ADMIN_EMAIL");
    }

    @Test
    void refusesAWeakPasswordWithoutRevealingIt() {
        assertThatThrownBy(() -> start("owner", "owner@example.com", "weakone"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("password")
                .hasMessageNotContaining("weakone");
        assertThat(accounts.count()).isZero();
    }

    @Test
    void refusesToTakeOverAnExistingCustomer() {
        save("owner", "CUSTOMER");

        assertThatThrownBy(() -> start("owner", "new@example.com", PASSWORD))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("already registered");
        assertThat(accounts.findByUsername("owner").orElseThrow().getRoles()).containsExactly("CUSTOMER");
    }

    private void start(String username, String email, String password) {
        new BootstrapAdminInitializer(accounts, new UserRegistry(accounts), passwordEncoder, validator,
                username, email, password).run(null);
    }

    private void save(String username, String role) {
        accounts.save(new AccountJpaEntity("id-" + username, username, username + "@example.com", "hash",
                List.of(role)));
    }
}
