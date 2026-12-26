package com.example.inventory.infrastructure.images;

import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import com.example.inventory.application.ports.ImageSize;
import com.example.inventory.application.ports.PhotoProcessor.Photo;
import com.example.inventory.application.ports.ProductImageFiles;

/**
 * Keeps the files in the database, next to the products. Plain JDBC gives the connection back as soon as the file is
 * read, so a client with a slow network does not hold one.
 */
@Component
public class DatabaseProductImageFiles implements ProductImageFiles {

    private final JdbcTemplate jdbc;

    public DatabaseProductImageFiles(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void store(String imageId, Photo photo) {
        jdbc.batchUpdate("INSERT INTO product_image_files (image_id, size, content) VALUES (?, ?, ?)", List.of(
                new Object[] { imageId, ImageSize.SMALL.label(), photo.small() },
                new Object[] { imageId, ImageSize.LARGE.label(), photo.large() }));
    }

    @Override
    public Optional<byte[]> read(String imageId, ImageSize size) {
        return jdbc.query("SELECT content FROM product_image_files WHERE image_id = ? AND size = ?",
                (row, number) -> row.getBytes(1), imageId, size.label()).stream().findFirst();
    }

    @Override
    public void delete(String imageId) {
        jdbc.update("DELETE FROM product_image_files WHERE image_id = ?", imageId);
    }

    @Override
    public String addressOf(String imageId, ImageSize size) {
        return "/images/" + imageId + "/" + size.label();
    }
}
