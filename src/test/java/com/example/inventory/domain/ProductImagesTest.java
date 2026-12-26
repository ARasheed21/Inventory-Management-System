package com.example.inventory.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.example.inventory.domain.entities.ProductImages;

class ProductImagesTest {

    private static final ProductImages THREE = new ProductImages("LAMP", List.of("a", "b", "c"));

    @Test
    void aNewPhotoComesLast() {
        ProductImages images = THREE.add("d");

        assertThat(images.getImageIds()).containsExactly("a", "b", "c", "d");
        assertThat(images.getProductId()).isEqualTo("LAMP");
    }

    @Test
    void thereIsRoomForFivePhotosOnly() {
        ProductImages four = THREE.add("d");
        four.requireRoom();
        ProductImages five = four.add("e");

        assertThatIllegalStateException().isThrownBy(five::requireRoom).withMessageContaining("5 photos");
        assertThatIllegalStateException().isThrownBy(() -> five.add("f"));
    }

    @Test
    void photosCanBePutInAnotherOrder() {
        assertThat(THREE.reorder(List.of("c", "a", "b")).getImageIds()).containsExactly("c", "a", "b");
    }

    @ParameterizedTest
    @ValueSource(strings = { "a,b", "a,b,x", "a,b,b", "a,b,c,c", "a,b,c,x", "" })
    void aNewOrderNamesExactlyTheCurrentPhotos(String ids) {
        assertThatIllegalStateException().isThrownBy(() -> THREE.reorder(List.of(ids.split(","))));
    }

    @Test
    void removingAPhotoKeepsTheOrderOfTheOthers() {
        ProductImages images = THREE.remove("b");

        assertThat(images.getImageIds()).containsExactly("a", "c");
        assertThat(images.contains("b")).isFalse();
        assertThat(images.contains("c")).isTrue();
    }

    @Test
    void photosBelongToAProduct() {
        assertThatIllegalArgumentException().isThrownBy(() -> new ProductImages(" ", List.of()));
    }
}
