package com.example.inventory.infrastructure.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.example.inventory.infrastructure.persistence.jpa.AccountJpaEntityRepository;
import jakarta.validation.Validator;

class BootstrapAdminWiringTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withBean(AccountJpaEntityRepository.class, () -> mock(AccountJpaEntityRepository.class))
            .withBean(PasswordEncoder.class, () -> mock(PasswordEncoder.class))
            .withBean(Validator.class, () -> mock(Validator.class))
            .withUserConfiguration(UserRegistry.class, BootstrapAdminInitializer.class);

    @Test
    void runsWithoutAProfile() {
        runner.run(context -> assertThat(context).hasSingleBean(BootstrapAdminInitializer.class));
    }

    @ParameterizedTest
    @ValueSource(strings = { "prod", "dev,prod" })
    void runsOnRealServers(String profiles) {
        runner.withPropertyValues("spring.profiles.active=" + profiles)
                .run(context -> assertThat(context).hasSingleBean(BootstrapAdminInitializer.class));
    }

    @ParameterizedTest
    @ValueSource(strings = { "dev", "local", "test" })
    void staysOutOfDevelopment(String profile) {
        runner.withPropertyValues("spring.profiles.active=" + profile)
                .run(context -> assertThat(context).doesNotHaveBean(BootstrapAdminInitializer.class));
    }
}
