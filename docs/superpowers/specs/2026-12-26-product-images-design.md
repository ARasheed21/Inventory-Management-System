# Product images: design for backend and app

Status: approved 2026-12-26, photos stored in PostgreSQL

A product gets up to five photos. The backend stores each one in two sizes, and the app shows them in the shop, on the product page and in the cart, also offline.

## Why

The shop is text only today: neither the product data nor the app has a photo. This is step 2 of the improvement report. It should make the app look like a real shop and show image loading done properly: small files, decoding at display size, and caching.

## Scope

- **In:** adding, ordering and deleting photos as an admin, photos in the shop, product page and cart, saved photos offline, photos for the sample products, and the updated shared contract.
- **Out:** an admin screen, photos on orders, captions, video, cropping, and the Jaspr web app, which only has to keep compiling.

There is no admin screen yet, so photos are added through Swagger or the sample script. The endpoints are ready for an Angular admin screen later.

## What the customer sees

```
 Shop                     Product                  Cart
+----------+----------+  +---------------------+  +---------------------+
|  photo   |  photo   |  |                     |  | [photo] Desk Lamp   |
|          |          |  |     large photo     |  |         45.00 each  |
| Desk     | Floor    |  |                     |  |         [-] 2 [+]   |
| Lamp     | Lamp     |  |        2 / 4        |  +---------------------+
| 45.00    | 99.00    |  +---------------------+  | [photo] Kettle      |
| In stock | In stock |  | Desk Lamp           |  |         35.00 each  |
+----------+----------+  | 45.00  Add to cart  |  |         [-] 1 [+]   |
```

- **Shop:** a grid with two columns on a phone and more on a wide screen. With text above 1.5 times the normal size it becomes a list with a small photo on the left, so nothing is cut off.
- **Product page:** swipe between photos. The photo grows from the grid into the page. A tap opens it full screen, where it can be zoomed.
- **Cart:** a small photo on each line.
- **No photo, or one that does not load:** a neutral picture icon in the same space. The page never jumps and shows no error for a photo.

## Approaches

The main choice is where the backend keeps the files.

| Storage | Good | Bad |
| --- | --- | --- |
| **A. In PostgreSQL (chosen)** | No new service or account. Works on any host, and a photo and its product are saved and backed up together | The database grows with every photo, so it suits hundreds of products rather than tens of thousands |
| B. Object storage (S3 or Cloudflare R2) | The usual choice for large shops, and a good CV keyword | Needs an account, keys and a stand-in service for tests, before the backend is even hosted |
| C. A folder on the server | Simple | Many hosts empty the disk on every deployment, and a backup needs two parts |

I recommend A because hosting is not chosen yet (step 1 of the report). The files sit behind an interface of their own, and the app accepts any image address. Moving to B later therefore needs no app update.

## Backend

### Endpoints

| Endpoint | Who | Result |
| --- | --- | --- |
| `POST /inventory/products/{id}/images` | Admin | Adds one photo at the end, sent as the form field `file`. Answers 201 with the image |
| `PUT /inventory/products/{id}/images/order` | Admin | Takes `imageIds` in the new order. The first one is the cover |
| `DELETE /inventory/products/{id}/images/{imageId}` | Admin | Deletes the photo in both sizes. Answers 204 |
| `GET /images/{imageId}/{size}` | Everyone, without login | The JPEG file. `size` is `small` or `large` |

Every product response gets `images`, a list in display order with `id`, `smallUrl` and `largeUrl`. It is empty for a product without photos. All of this only adds to the contract, so the current app keeps working.

The addresses start with `/` and continue the API address. A complete `https://` address is also allowed, for object storage later. The contract describes both.

### Rules for an upload

| Rule | Otherwise |
| --- | --- |
| JPEG or PNG, decided by the content and not by the file name | 400 |
| At most 25 megapixels, checked before the picture is decoded | 400 |
| At most 10 MB | 413 |
| At most 5 photos per product | 409 |
| The product exists | 404 |
| A new order names exactly the current photos | 409 |

### How a photo is processed

1. Read the type and the size in pixels, and refuse what breaks a rule.
2. Turn it upright and make two JPEGs: small (480 pixels on the longer side) and large (1,200). Smaller originals are not enlarged, and transparent areas become white.
3. Lock the product, count its photos again and save. The slow work in step 2 happens before the lock, so it never blocks an order.

The original is not kept. Making new files also removes hidden data such as the place where a photo was taken. Only one photo is processed at a time, which limits the memory a server needs.

This uses the Thumbnailator library (0.4.21). In a quick trial, a 12-megapixel test picture took less than a second, came out upright and had lost its hidden data. The trial also showed that Thumbnailator enlarges small pictures and turns transparency black by default, so both need explicit handling and a test.

### Data and code

- Migration `V6` adds `product_images` (id, product, position, created) and `product_image_files` (image, size, content). Deleting a product row deletes its photos.
- `ProductImages` in the domain holds the rules for five photos and their order. `Product` itself does not change, so placing an order never loads photos, and changing photos never makes an admin’s open product form outdated.
- New commands, handlers and interfaces follow the existing layers. Reading a file uses plain JDBC, so a slow phone does not hold a database connection.
- A product list loads the photo addresses of the whole page with one extra query.

### Serving and security

- A photo never changes under its address. A replacement gets a new id, so clients may keep files for a year (`Cache-Control: public, max-age=31536000, immutable`).
- Reading is public because a browser’s image tag cannot send a login. Ids are random, and product photos are not secret.
- An expired login sent along must not block a photo, so `/images/**` ignores the token, like login and refresh do today.
- Customers and warehouse users are refused before their upload is read.
- The error handler answers an oversized file with 413 and a malformed form with 400. Both would be 500 today.

## App

### Loading and performance

| Concern | Choice |
| --- | --- |
| Traffic | Grid and cart load `small`. The product page loads `large` and shows the cached small photo until it arrives |
| Memory | Each photo is decoded at the size it is drawn, not at its full size |
| Repeated loading | `cached_network_image` keeps up to 500 files for 30 days on the phone |
| Security | Photos go through the same certificate pins as the API. A test proves it |

`cached_network_image` stays at 3.4.1 for now, because version 4 needs Flutter 3.44 and the project uses 3.38.7. The upgrade belongs to step 9 of the report.

### Working with phase 6

- Saved products gain an `images` column, and the phone’s database goes from version 1 to 2. Products that are already saved stay and get their photos with the next refresh.
- Offline, a photo appears if this phone has loaded that size before. Otherwise the picture icon appears.
- Logging out still deletes saved products and orders. Photo files stay, because they are public and hold nothing about the customer.

### Code

- `core`: `Product` gets a list of `ProductImage` (small and large address). The product repository turns the contract’s addresses into complete ones and saves them. `core` stays free of Flutter.
- `app`: one shared `ProductPhoto` widget draws every photo and its fallback. The catalog gets the grid, the gallery and the full-screen view.
- Screen readers hear “Photo 2 of 4 of Desk Lamp” in the gallery. In the grid and cart the photo is skipped, because the name is right beside it.
- The growing-photo animation is off when the phone asks for reduced motion.

### Sample photos

The sample script adds a photo to every sample product except one, which shows the fallback. A few products get three, to show the gallery. It also fills in products that already exist without photos. The photos are free to use without conditions (CC0 or public domain), shrunk before they enter the repository, and listed with their sources.

## Tests

Tests are written first, as in the earlier phases.

- **Upload:** each rule in the table above, sideways and transparent pictures, small pictures, and hidden data being gone.
- **Two uploads at once** on a product with four photos: one works and one gets 409.
- **Access:** customer and warehouse get 403 for changes. A photo opens without a login and with an expired one.
- **Speed:** the number of database queries for a product page of the list stays fixed, with and without photos.
- **Migration** and all of the above on H2 and PostgreSQL. The 10 MB limit is tested over a real connection, because mocked requests skip it.
- **App screens:** with photos, without, and with failing ones, in light and dark, with double text size on a small phone.
- **App data:** upgrading a version 1 database keeps its products, and saved photos return offline.
- **Emulator journey:** the shop shows a photo, the product page opens, and swiping works.

## Build order

1. **Backend pull request:** migration, endpoints, tests, the regenerated contract pushed to `inventory-shared-contracts`, and the documents your rules require (README, changelog, decision record).
2. **App pull request:** regenerated client, saved data, photo widget, screens, sample photos.

The backend goes first. An older backend simply sends no photos, so the app shows the fallback instead of failing.

## Choices I made for you

Say so if you want any of these different.

| Choice | Alternative |
| --- | --- |
| Two-column grid in the shop | Keep today’s list and add a small photo |
| Five photos per product | Only one, without a gallery |
| Photos readable without a login | Login needed, which makes the later web screens harder |
| JPEG output | WebP is smaller, but Java cannot write it without extra native code |
| No photos on orders | Show today’s cover beside each ordered product |

## Known limits

- A deleted photo disappears from the shop at once, but a phone that loaded it may keep the file until its cache clears it.
- Who added or removed a photo does not appear in the audit history.
- If the reply to an upload is lost and the admin tries again, the photo is there twice and one has to be deleted.
