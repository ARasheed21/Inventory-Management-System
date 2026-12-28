package com.example.inventory.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ProductImageResponse", description = "A product photo in two sizes, both JPEG. An address that starts with a slash continues the API address (http://localhost:8080/api). Others are complete https addresses")
public record ProductImageResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Photo identifier", example = "0b0f7f0e-6d0f-4a53-9f43-4f1f6f1c2d3e") String id,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "At most 480 pixels on the longer side, for lists. Needs no login. The file behind an address never changes", example = "/images/0b0f7f0e-6d0f-4a53-9f43-4f1f6f1c2d3e/small") String smallUrl,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "At most 1,200 pixels on the longer side, for the product page. Needs no login. The file behind an address never changes", example = "/images/0b0f7f0e-6d0f-4a53-9f43-4f1f6f1c2d3e/large") String largeUrl) {
}
