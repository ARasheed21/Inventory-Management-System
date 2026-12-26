package com.example.inventory.application.ports;

import org.springframework.core.io.InputStreamSource;

public interface PhotoProcessor {

    /**
     * Turns an uploaded picture into two upright JPEG files without hidden data.
     *
     * @throws IllegalArgumentException when it is not a JPEG or PNG, has too many pixels or is damaged
     */
    Photo process(InputStreamSource upload);

    /** Both sizes of a photo as JPEG files. */
    record Photo(byte[] small, byte[] large) {
    }
}
