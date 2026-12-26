package com.example.inventory.web.controllers;

import java.time.Duration;

import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import com.example.inventory.application.handlers.GetProductImageFileQueryHandler;
import com.example.inventory.application.queries.GetProductImageFileQuery;
import com.example.inventory.web.dto.ApiError;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;

@RestController
@Tag(name = "Product photos", description = "Photos of products: up to 5 per product, each in two sizes")
public class ProductImageController {

    /** A photo never changes under its address, because another picture gets another id. */
    private static final CacheControl FOR_A_YEAR = CacheControl.maxAge(Duration.ofDays(365)).cachePublic().immutable();

    private final GetProductImageFileQueryHandler getProductImageFileQueryHandler;

    public ProductImageController(GetProductImageFileQueryHandler getProductImageFileQueryHandler) {
        this.getProductImageFileQueryHandler = getProductImageFileQueryHandler;
    }

    @GetMapping("/images/{imageId}/{size}")
    @SecurityRequirements
    @Operation(summary = "Open a product photo", description = "Returns the JPEG file. Needs no login, and an expired access token does no harm. Clients may keep the file for a year.")
    @ApiResponse(responseCode = "200", description = "The JPEG file",
            content = @Content(mediaType = MediaType.IMAGE_JPEG_VALUE, schema = @Schema(type = "string", format = "binary")))
    @ApiResponse(responseCode = "404", description = "No such photo or size",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    public ResponseEntity<byte[]> getImage(@PathVariable String imageId,
            @Parameter(description = "Longer side of the picture: at most 480 (small) or 1,200 pixels (large)",
                    schema = @Schema(type = "string", allowableValues = { "small", "large" }))
            @PathVariable String size) {
        byte[] file = getProductImageFileQueryHandler.handle(new GetProductImageFileQuery(imageId, size));
        return ResponseEntity.ok().contentType(MediaType.IMAGE_JPEG).cacheControl(FOR_A_YEAR).body(file);
    }
}
