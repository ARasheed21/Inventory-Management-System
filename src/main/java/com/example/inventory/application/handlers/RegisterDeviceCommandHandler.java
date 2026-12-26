package com.example.inventory.application.handlers;

import org.springframework.stereotype.Component;

import com.example.inventory.application.RetryingTransaction;
import com.example.inventory.application.commands.RegisterDeviceCommand;
import com.example.inventory.application.ports.PushDevices;

@Component
public class RegisterDeviceCommandHandler {

    private final PushDevices devices;
    private final RetryingTransaction transaction;

    public RegisterDeviceCommandHandler(PushDevices devices, RetryingTransaction transaction) {
        this.devices = devices;
        this.transaction = transaction;
    }

    /** @return false if the login has ended */
    public boolean handle(RegisterDeviceCommand command) {
        return transaction.execute(() -> devices.register(command.sessionId(), command.installationId()));
    }
}
