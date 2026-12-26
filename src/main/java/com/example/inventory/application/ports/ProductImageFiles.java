package com.example.inventory.application.ports;

import java.util.Optional;

import com.example.inventory.application.ports.PhotoProcessor.Photo;

/** Keeps the files of product photos. A file never changes: another picture gets another id. */
public interface ProductImageFiles {

    void store(String imageId, Photo photo);

    Optional<byte[]> read(String imageId, ImageSize size);

    void delete(String imageId);

    /** Where clients load the file: relative to the API address when it starts with a slash, otherwise complete. */
    String addressOf(String imageId, ImageSize size);
}
