package com.example.inventory.application.commands;

/** @param sessionId the login that receives messages on the phone */
public record RegisterDeviceCommand(String sessionId, String installationId) {
}
