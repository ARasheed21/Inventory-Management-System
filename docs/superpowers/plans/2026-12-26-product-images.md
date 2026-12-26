# Product Images Implementation Plan (backend)

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A product has up to five photos, stored in two sizes and served to everyone.

**Architecture:** `ProductImages` (domain) owns the limit of five and the order. The files sit behind the port
`ProductImageFiles`, today a PostgreSQL table read with plain JDBC. Pictures are processed behind the port
`PhotoProcessor`, before the product is locked.

**Tech Stack:** Spring Boot 3.5, Java 21, Thumbnailator 0.4.21, Flyway, JUnit 5.

**Spec:** `docs/superpowers/specs/2026-12-26-product-images-design.md` (approved)

**Execution:** in one session, task by task, then a review of the whole branch. The app has its own plan in its
repository.

## Global Constraints

- One failing test, then the minimal code, then the next test (AGENTS.md section 2).
- `domain` and `application` never depend on `infrastructure` or `web` (`ArchitectureTest`).
- JPEG or PNG by content; at most 25,000,000 pixels, 10 MB and 5 photos per product.
- `small` is 480 and `large` 1,200 pixels on the longer side. Never enlarged, transparency becomes white.
- Status codes: 400 type, pixels, malformed form; 413 size; 409 sixth photo or wrong order list; 404 no product or photo.
- `Cache-Control: public, max-age=31536000, immutable` on photos only, never on errors.
- `products.version` does not change when photos do.
- SQL runs on H2 and PostgreSQL. Released migrations stay as they are; the new one is `V6`.

## Review Focus

- A picture whose header is fine but whose data is cut off or damaged: 400, not 500 (Task 2).
- A very long, thin picture, whose short side would round to 0 pixels: still works (Task 2).
- `GET /images/...` with `Accept: image/*` for a photo that is gone: a 404 in the standard form, not a 500 (Task 4).
- An upload sent as JSON, without `file`, or with an empty file: 400 or 415, not 500 (Task 5).
- A customer who sends an oversized file gets 403, which proves the file was not read first (Task 5).

---

### Task 1: The rules for five photos and their order

**Files:** create `domain/entities/ProductImages.java`. Test: `domain/ProductImagesTest`.

**Produces:** immutable `ProductImages(String productId, List<String> imageIds)` with `int MAX_IMAGES = 5`,
`void requireRoom()`, `ProductImages add(String)`, `ProductImages reorder(List<String>)`, `ProductImages remove(String)`,
`boolean contains(String)`, `getProductId()`, `getImageIds()`.

- [ ] Tests: add puts the photo last; a sixth throws `IllegalStateException`; reorder returns the new order; a
  missing, unknown, repeated or additional id throws `IllegalStateException`; remove keeps the order of the rest
- [ ] Commit `feat: limit and order the photos of a product`

### Task 2: From an upload to two JPEGs

**Files:** `pom.xml` (`net.coobird:thumbnailator:0.4.21`), create `application/ports/PhotoProcessor.java`,
`infrastructure/images/ThumbnailatorPhotoProcessor.java`. Tests: `infrastructure/images/ThumbnailatorPhotoProcessorTest`,
helper `TestPictures`.

**Produces:** `PhotoProcessor.Photo process(InputStreamSource upload)`, `record Photo(byte[] small, byte[] large)`.
A picture that breaks a rule throws `IllegalArgumentException`. One picture at a time (`ReentrantLock`), and the
upload is read inside the lock.

- [ ] Tests: 2000x1000 gives 480x240 and 1200x600; 300x200 stays 300x200 in both; PNG becomes JPEG; transparent
  becomes white; orientation 6 comes out upright; EXIF text is gone; GIF, text and empty input are refused; a PNG
  header of 5001x5000 is refused without decoding; cut-off data is refused; 3000x2 works
- [ ] Commit `feat: turn an uploaded picture into two clean JPEGs`

### Task 3: Tables and storage

**Files:** create `V6__product_images.sql`, `domain/repositories/ProductImageRepository.java`,
`application/ports/ProductImageFiles.java`, `application/ports/ImageSize.java`, `persistence/jpa/ProductImageJpaEntity`,
`ProductImageJpaEntityRepository`, `JpaProductImageRepository`, `infrastructure/images/DatabaseProductImageFiles.java`.
Test: `infrastructure/persistence/ProductImageStorageIntegrationTest`.

**Produces:**
- `product_images(id, product_id -> products.external_id, position, created_at)` and
  `product_image_files(image_id, size, content)`, key `(image_id, size)`, both `ON DELETE CASCADE`
- `ProductImageRepository`: `ProductImages findByProductId(String)`,
  `Map<String, ProductImages> findByProductIds(Collection<String>)`, `void save(ProductImages)`
- `ProductImageFiles`: `void store(String imageId, Photo)`, `Optional<byte[]> read(String imageId, ImageSize)`,
  `void delete(String imageId)`, `String addressOf(String imageId, ImageSize)` = `/images/{id}/{small|large}`

- [ ] Tests: saved order comes back, also after reorder and remove; bytes come back per size; deleting the product row
  empties both tables; the lookup for many products takes one query
- [ ] Commit `feat: store product photos in the database`

### Task 4: Products list their photos, and everyone can open them

**Files:** create `application/dto/ProductImageResponse.java`, `application/handlers/ProductResponses.java`,
`application/queries/GetProductImageFileQuery.java` and its handler, `web/dto/ProductImageResponse.java`,
`web/controllers/ProductImageController.java`; modify both `ProductResponse`, the four product handlers,
`ProductMapper`, `SecurityConfig`, `ApiExceptionHandler`. Test: `web/ProductImageIntegrationTest`.

**Produces:** `images: [{id, smallUrl, largeUrl}]` in every product response, `GET /images/{imageId}/{size}`,
`ProductResponses.of(Product)` and `of(List<Product>)`.

- [ ] Tests: list, details, create and update show `images`, empty without photos; a page of 2 and of 6 products needs
  the same number of queries, with and without photos; a photo opens without a login and with an expired one, with the
  cache header; unknown photo or size is 404 in the standard form, also for `Accept: image/jpeg`, and is not cached
- [ ] Commit `feat: show the photos of a product`

### Task 5: Admins add, order and delete photos

**Files:** create `AddProductImageCommand(String productId, InputStreamSource file)`,
`ReorderProductImagesCommand(String productId, List<String> imageIds)`,
`DeleteProductImageCommand(String productId, String imageId)`, their handlers, `web/dto/ReorderProductImagesRequest.java`;
modify `ProductImageController`, `SecurityConfig`, `ApiExceptionHandler`, `application.yml`.
Tests: `web/ProductImageIntegrationTest`, `web/ProductImageUploadIntegrationTest` (real port).

Settings: `max-file-size: 10MB`, `max-request-size: 11MB`, `server.tomcat.max-swallow-size: 50MB`.
The order endpoint answers 200 with the images in their new order.

- [ ] Tests: each status code of the design's table; the first id becomes the cover; deleting removes both files, and
  a photo of another product is 404; the product's `version` stays; customer and warehouse get 403, no login 401
- [ ] Tests for bad input: JSON instead of a form 415, no `file` 400, empty file 400, unreadable order list 400
- [ ] Two uploads at once with four photos: one 201 and one 409, five photos afterwards
- [ ] Over a real connection: 10 MB and one byte is 413 in the standard form, the same as a customer is 403, and a
  photo just below the limit is 201
- [ ] Commit `feat: let admins manage product photos`

### Task 6: Contract and documents

- [ ] `mvn test -Dtest=OpenApiContractExportTest`, push the submodule, bump the pointer
- [ ] README (features, limits, test count), CHANGELOG, ADR `2026-12-26-product-photos-in-the-database.md`, pitfalls,
  AGENTS.md (test count, status table)
- [ ] `mvn clean verify`, independent review, fixes, draft pull request, ready when GitHub is green
