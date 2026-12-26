package com.example.inventory.application.ports;

import java.util.Arrays;
import java.util.Optional;

/** The sizes every photo is kept in. */
public enum ImageSize {
    SMALL("small"),
    LARGE("large");

    private final String label;

    ImageSize(String label) {
        this.label = label;
    }

    /** As written in addresses. */
    public String label() {
        return label;
    }

    public static Optional<ImageSize> of(String label) {
        return Arrays.stream(values()).filter(size -> size.label.equals(label)).findFirst();
    }
}
