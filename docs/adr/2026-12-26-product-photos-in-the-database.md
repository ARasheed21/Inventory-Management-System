# Product photos in the database, readable without a login

## Status

Accepted

## Context

Products need photos. The backend is not hosted anywhere yet, so there is no file storage to rely on, and many hosts
empty the disk with every deployment. A browser's image tag cannot send a login.

## Decision

- **PostgreSQL keeps the files**, in a table of their own (`product_image_files`). They sit behind the port
  `ProductImageFiles`, which also decides their address, so object storage can replace the table later without an app
  update.
- **Two JPEG files per photo**, 480 and 1,200 pixels on the longer side. The original is not kept. Making new files
  removes hidden data such as the place where a photo was taken.
- **Thumbnailator 0.4.21 makes them.** It turns photos upright and scales well, which Java alone does not do in a few
  lines. It is one small library without dependencies of its own.
- **Photos are public**, and their ids are random. A photo never changes under its address, so clients may keep it for a
  year.
- **Photos are not part of `Product`.** Placing an order does not load them, and changing them does not change the
  product's version.

Object storage was rejected for now, because it needs an account, keys and a stand-in for tests. WebP was rejected,
because Java cannot write it without native code.

## Consequences

- The database and its backups grow by a few hundred kilobytes per photo. That suits hundreds of products, not tens of
  thousands.
- One picture is processed at a time, so many uploads at once are slow. Orders do not wait for them.
- Someone who knows the address of a deleted photo gets 404, but phones and browsers may still show their copy.
- The audit history does not record who changed a photo.
