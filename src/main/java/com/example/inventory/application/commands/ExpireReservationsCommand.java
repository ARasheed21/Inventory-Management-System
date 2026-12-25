package com.example.inventory.application.commands;

import java.util.List;

public record ExpireReservationsCommand(List<String> orderIds) {
}
