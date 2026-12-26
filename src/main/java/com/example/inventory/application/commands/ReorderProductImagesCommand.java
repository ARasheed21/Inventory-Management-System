package com.example.inventory.application.commands;

import java.util.List;

public record ReorderProductImagesCommand(String productId, List<String> imageIds) {
}
