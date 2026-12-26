package com.example.inventory.web.controllers;

import java.time.Duration;
import java.util.List;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.example.inventory.application.commands.AddProductImageCommand;
import com.example.inventory.application.commands.DeleteProductImageCommand;
import com.example.inventory.application.commands.ReorderProductImagesCommand;
import com.example.inventory.application.handlers.AddProductImageCommandHandler;
import com.example.inventory.application.handlers.DeleteProductImageCommandHandler;
import com.example.inventory.application.handlers.GetProductImageFileQueryHandler;
import com.example.inventory.application.handlers.ReorderProductImagesCommandHandler;
import com.example.inventory.application.queries.GetProductImageFileQuery;
import com.example.inventory.web.dto.ApiError;
import com.example.inventory.web.dto.ProductImageResponse;
import com.example.inventory.web.dto.ReorderProductImagesRequest;
import com.example.inventory.web.mapper.ProductMapper;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

@RestController
@Tag(name = "Product photos", description = "Photos of products: up to 5 per product, each in two sizes")
public class ProductImageController {

    /** A photo never changes under its address, because another picture gets another id. */
    private static final CacheControl FOR_A_YEAR = CacheControl.maxAge(Duration.ofDays(365)).cachePublic().immutable();

    private final AddProductImageCommandHandler addProductImageCommandHandler;
    private final ReorderProductImagesCommandHandler reorderProductImagesCommandHandler;
    private final DeleteProductImageCommandHandler deleteProductImageCommandHandler;
    private final GetProductImageFileQueryHandler getProductImageFileQueryHandler;
    private final ProductMapper productMapper;

    public ProductImageController(AddProductImageCommandHandler addProductImageCommandHandler,
            ReorderProductImagesCommandHandler reorderProductImagesCommandHandler,
            DeleteProductImageCommandHandler deleteProductImageCommandHandler,
            GetProductImageFileQueryHandler getProductImageFileQueryHandler, ProductMapper productMapper) {
        this.addProductImageCommandHandler = addProductImageCommandHandler;
        this.reorderProductImagesCommandHandler = reorderProductImagesCommandHandler;
        this.deleteProductImageCommandHandler = deleteProductImageCommandHandler;
        this.getProductImageFileQueryHandler = getProductImageFileQueryHandler;
        this.productMapper = productMapper;
    }

    @PostMapping(path = "/inventory/products/{id}/images", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Add a product photo", description = "Adds a JPEG or PNG as the last photo of the product. It is turned upright, saved as JPEG in two sizes and loses hidden data such as the place. The original is not kept.")
    @ApiResponse(responseCode = "201", description = "Photo added")
    @ApiResponse(responseCode = "400", description = "Not a JPEG or PNG, damaged, more than 25 megapixels, or no file",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "401", description = "Not signed in",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "403", description = "Only admins change photos",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "No such product",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "409", description = "The product already has 5 photos, or the server is busy with other photos",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "413", description = "The file is larger than 10 MB",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "415", description = "Not a multipart form",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    public ResponseEntity<ProductImageResponse> addImage(@PathVariable String id,
            @Parameter(description = "The picture: JPEG or PNG, at most 10 MB and 25 megapixels")
            @RequestPart("file") MultipartFile file) {
        var image = addProductImageCommandHandler.handle(new AddProductImageCommand(id, file));
        return ResponseEntity.status(HttpStatus.CREATED).body(productMapper.toWebImage(image));
    }

    @PutMapping("/inventory/products/{id}/images/order")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Order the photos of a product", description = "Puts the photos in the given order and returns them in it. The first one is the cover.")
    @ApiResponse(responseCode = "200", description = "Photos in their new order")
    @ApiResponse(responseCode = "400", description = "The list is missing or unreadable",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "401", description = "Not signed in",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "403", description = "Only admins change photos",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "No such product",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "409", description = "The list does not name each current photo once",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "415", description = "Not JSON",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    public ResponseEntity<List<ProductImageResponse>> reorderImages(@PathVariable String id,
            @Valid @RequestBody ReorderProductImagesRequest request) {
        var images = reorderProductImagesCommandHandler
                .handle(new ReorderProductImagesCommand(id, request.imageIds()));
        return ResponseEntity.ok(images.stream().map(productMapper::toWebImage).toList());
    }

    @DeleteMapping("/inventory/products/{id}/images/{imageId}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Delete a product photo", description = "Deletes the photo in both sizes. Phones and browsers that loaded it may keep their copy.")
    @ApiResponse(responseCode = "204", description = "Photo deleted")
    @ApiResponse(responseCode = "401", description = "Not signed in",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "403", description = "Only admins change photos",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "No such product, or the product has no such photo",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    public ResponseEntity<Void> deleteImage(@PathVariable String id, @PathVariable String imageId) {
        deleteProductImageCommandHandler.handle(new DeleteProductImageCommand(id, imageId));
        return ResponseEntity.noContent().build();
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
