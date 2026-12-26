package com.example.inventory.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.image.BufferedImage;
import java.util.List;
import java.util.Map;
import java.util.Random;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;

import com.example.inventory.TestPictures;
import com.example.inventory.application.ports.ImageSize;
import com.example.inventory.application.ports.PhotoProcessor;
import com.example.inventory.application.ports.PhotoProcessor.Photo;
import com.example.inventory.application.ports.ProductImageFiles;
import com.example.inventory.domain.entities.ProductImages;
import com.example.inventory.domain.repositories.ProductImageRepository;

/** Uses the products LAMP, BULB and CHAIR, which have no photos at the start. */
@SpringBootTest
@ActiveProfiles("test")
@Sql(scripts = "/catalog-test-data.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class ProductImageStorageIntegrationTest {

    @Autowired
    private ProductImageRepository images;

    @Autowired
    private ProductImageFiles files;

    @Autowired
    private PhotoProcessor photos;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void theOrderOfThePhotosIsKept() {
        images.save(new ProductImages("LAMP", List.of("a", "b", "c")));
        assertThat(images.findByProductId("LAMP").getImageIds()).containsExactly("a", "b", "c");

        images.save(new ProductImages("LAMP", List.of("c", "a", "d")));
        assertThat(images.findByProductId("LAMP").getImageIds()).containsExactly("c", "a", "d");
    }

    @Test
    void photosOfSeveralProductsAreFoundTogether() {
        images.save(new ProductImages("LAMP", List.of("a", "b")));
        images.save(new ProductImages("CHAIR", List.of("c")));

        Map<String, ProductImages> found = images.findByProductIds(List.of("LAMP", "BULB", "CHAIR"));

        assertThat(found).containsOnlyKeys("LAMP", "CHAIR");
        assertThat(found.get("LAMP").getImageIds()).containsExactly("a", "b");
        assertThat(images.findByProductId("BULB").getImageIds()).isEmpty();
        assertThat(images.findByProductIds(List.of())).isEmpty();
    }

    @Test
    void bothSizesOfAFileAreKeptUntilItIsDeleted() {
        images.save(new ProductImages("LAMP", List.of("a", "b")));
        files.store("a", new Photo(new byte[] { 1 }, new byte[] { 2, -3 }));
        files.store("b", new Photo(new byte[] { 4 }, new byte[] { 5 }));

        assertThat(files.read("a", ImageSize.SMALL)).hasValue(new byte[] { 1 });
        assertThat(files.read("a", ImageSize.LARGE)).hasValue(new byte[] { 2, -3 });

        files.delete("a");

        assertThat(files.read("a", ImageSize.SMALL)).isEmpty();
        assertThat(files.read("a", ImageSize.LARGE)).isEmpty();
        assertThat(files.read("b", ImageSize.LARGE)).hasValue(new byte[] { 5 });
    }

    /** Noise is the hardest picture to compress. */
    @Test
    void theLargestPossibleFileFits() {
        BufferedImage noise = new BufferedImage(1200, 1200, BufferedImage.TYPE_INT_RGB);
        Random random = new Random(1);
        for (int y = 0; y < 1200; y++) {
            for (int x = 0; x < 1200; x++) {
                noise.setRGB(x, y, random.nextInt());
            }
        }
        Photo photo = photos.process(new ByteArrayResource(TestPictures.encode(noise, "png")));
        images.save(new ProductImages("LAMP", List.of("a")));

        files.store("a", photo);

        assertThat(files.read("a", ImageSize.LARGE)).hasValue(photo.large());
    }

    @Test
    void deletingAProductDeletesItsPhotos() {
        images.save(new ProductImages("LAMP", List.of("a")));
        files.store("a", new Photo(new byte[] { 1 }, new byte[] { 2 }));

        jdbc.update("DELETE FROM products WHERE external_id = 'LAMP'");

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM product_images", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM product_image_files", Integer.class)).isZero();
    }

    @Test
    void addressesContinueTheApiAddress() {
        assertThat(files.addressOf("a", ImageSize.SMALL)).isEqualTo("/images/a/small");
        assertThat(files.addressOf("a", ImageSize.LARGE)).isEqualTo("/images/a/large");
    }
}
