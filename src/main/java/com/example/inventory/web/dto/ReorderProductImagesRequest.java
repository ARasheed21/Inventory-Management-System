package com.example.inventory.web.dto;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

@Schema(name = "ReorderProductImagesRequest", description = "The new display order of a product's photos")
public record ReorderProductImagesRequest(
        @Schema(description = "Every current photo of the product, once each, in the new order. The first one becomes the cover",
                example = "[\"0b0f7f0e-6d0f-4a53-9f43-4f1f6f1c2d3e\"]", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "imageIds is required") List<@NotBlank(message = "A photo id must not be empty") String> imageIds) {
}
