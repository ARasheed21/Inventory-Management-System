package com.example.inventory.infrastructure.payments;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

import com.example.inventory.application.ports.PaymentGateway;
import com.example.inventory.infrastructure.security.DevelopmentProfiles;

@Configuration
@EnableConfigurationProperties(PaymobSettings.class)
class PaymentConfig {

    private static final Logger log = LoggerFactory.getLogger(PaymentConfig.class);

    /** On a real server, simulated payments would let every customer order for free. */
    @Bean
    PaymentGateway paymentGateway(PaymobSettings settings, Environment environment) {
        if (settings.isEmpty() && DevelopmentProfiles.isActive(environment)) {
            log.info("No keys for Paymob, so payments are simulated");
            return new SimulatedPaymentGateway();
        }
        settings.validate();
        return new PaymobPaymentGateway(settings);
    }

    @Bean
    PaymobCallbacks paymobCallbacks(PaymobSettings settings) {
        return new PaymobCallbacks(settings);
    }
}
