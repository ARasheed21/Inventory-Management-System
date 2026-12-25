package com.example.inventory.infrastructure.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.example.inventory.infrastructure.persistence.jpa.AccountJpaEntityRepository;

class DevelopmentAccountSeederTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withBean(AccountJpaEntityRepository.class, () -> mock(AccountJpaEntityRepository.class))
            .withBean(PasswordEncoder.class, () -> mock(PasswordEncoder.class))
            .withUserConfiguration(DevelopmentAccountSeeder.class);

    @Test
    void demoAccountsAreNotCreatedWithoutAProfile() {
        runner.run(context -> assertThat(context).doesNotHaveBean(DevelopmentAccountSeeder.class));
    }

    @ParameterizedTest
    @ValueSource(strings = { "prod", "production", "staging", "dev,prod", "local,production" })
    void demoAccountsAreNotCreatedOutsideDevelopment(String profiles) {
        runner.withPropertyValues("spring.profiles.active=" + profiles)
                .run(context -> assertThat(context).doesNotHaveBean(DevelopmentAccountSeeder.class));
    }

    @ParameterizedTest
    @ValueSource(strings = { "dev", "local", "test", "dev,local" })
    void demoAccountsAreCreatedForDevelopment(String profiles) {
        runner.withPropertyValues("spring.profiles.active=" + profiles)
                .run(context -> assertThat(context).hasSingleBean(DevelopmentAccountSeeder.class));
    }
}
