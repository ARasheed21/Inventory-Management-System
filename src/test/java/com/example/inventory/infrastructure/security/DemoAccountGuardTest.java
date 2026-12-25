package com.example.inventory.infrastructure.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.example.inventory.infrastructure.persistence.jpa.AccountJpaEntity;
import com.example.inventory.infrastructure.persistence.jpa.AccountJpaEntityRepository;

class DemoAccountGuardTest {

    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder(4);
    private final AccountJpaEntityRepository accounts = mock(AccountJpaEntityRepository.class);
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withBean(AccountJpaEntityRepository.class, () -> accounts)
            .withBean(PasswordEncoder.class, () -> passwordEncoder)
            .withUserConfiguration(DemoAccountGuard.class);

    @ParameterizedTest
    @ValueSource(strings = { "admin", "warehouse", "customer" })
    void aRealServerRefusesToStartWithADemoLogin(String username) {
        accountExists(username, username);

        runner.run(context -> assertThat(context).getFailure().hasMessageContaining("'" + username + "'"));
    }

    @Test
    void aRealServerStartsWhenTheDemoPasswordWasChanged() {
        accountExists("admin", "s3cret-pass");

        runner.run(context -> assertThat(context).hasNotFailed());
    }

    @Test
    void developmentMachinesMayKeepTheDemoLogins() {
        accountExists("admin", "admin");

        runner.withPropertyValues("spring.profiles.active=dev")
                .run(context -> assertThat(context).hasNotFailed());
    }

    private void accountExists(String username, String password) {
        when(accounts.findByUsername(username)).thenReturn(Optional.of(new AccountJpaEntity("id", username,
                username + "@example.com", passwordEncoder.encode(password), List.of("ADMIN"))));
    }
}
