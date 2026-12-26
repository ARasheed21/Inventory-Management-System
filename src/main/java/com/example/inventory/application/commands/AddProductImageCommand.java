package com.example.inventory.application.commands;

import org.springframework.core.io.InputStreamSource;

/** The upload is only opened when its turn comes, so waiting uploads take no memory. */
public record AddProductImageCommand(String productId, InputStreamSource upload) {
}
