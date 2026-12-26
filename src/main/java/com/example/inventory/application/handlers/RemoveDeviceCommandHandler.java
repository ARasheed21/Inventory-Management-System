package com.example.inventory.application.handlers;

import org.springframework.stereotype.Component;

import com.example.inventory.application.commands.RemoveDeviceCommand;
import com.example.inventory.application.ports.PushDevices;

@Component
public class RemoveDeviceCommandHandler {

    private final PushDevices devices;

    public RemoveDeviceCommandHandler(PushDevices devices) {
        this.devices = devices;
    }

    public void handle(RemoveDeviceCommand command) {
        devices.remove(command.sessionId());
    }
}
