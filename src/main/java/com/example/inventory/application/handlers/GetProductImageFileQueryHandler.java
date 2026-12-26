package com.example.inventory.application.handlers;

import org.springframework.stereotype.Component;

import com.example.inventory.application.ResourceNotFoundException;
import com.example.inventory.application.ports.ImageSize;
import com.example.inventory.application.ports.ProductImageFiles;
import com.example.inventory.application.queries.GetProductImageFileQuery;

@Component
public class GetProductImageFileQueryHandler {

    private final ProductImageFiles files;

    public GetProductImageFileQueryHandler(ProductImageFiles files) {
        this.files = files;
    }

    /** The JPEG file. */
    public byte[] handle(GetProductImageFileQuery query) {
        return ImageSize.of(query.size())
                .flatMap(size -> files.read(query.imageId(), size))
                .orElseThrow(() -> new ResourceNotFoundException("Photo not found: " + query.imageId()));
    }
}
