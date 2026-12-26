CREATE TABLE product_images (
    id VARCHAR(255) NOT NULL,
    product_id VARCHAR(255) NOT NULL,
    position INTEGER NOT NULL,
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_product_images_product FOREIGN KEY (product_id) REFERENCES products (external_id) ON DELETE CASCADE
);
CREATE INDEX idx_product_images_product ON product_images (product_id, position);

-- The JPEG files, apart from the list above, so that reading a product never loads them
CREATE TABLE product_image_files (
    image_id VARCHAR(255) NOT NULL,
    size VARCHAR(10) NOT NULL,
    content BYTEA NOT NULL,
    PRIMARY KEY (image_id, size),
    CONSTRAINT fk_product_image_files_image FOREIGN KEY (image_id) REFERENCES product_images (id) ON DELETE CASCADE
);
