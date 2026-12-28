# Typed Contract Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A client generated from `openapi.yaml` reads every answer as typed data.

**Why:** The staff dashboard (Angular) generates its API code. Most answers are described as `*/*`, which its generator
reads as files, and no answer field is marked as always present.

**Architecture:** Only the description changes. springdoc gets a default media type, one `OpenApiCustomizer` describes
every error, and the response records say which fields are required.

**Spec:** https://claude.ai/artifact/3eeK1xtWw2TnpSr4AbkoBk (approved 28 Dec 2026), section "Backend additions", phase 1

## Global Constraints

- The data that the server returns stays the same. One exception: the 429 of the login gets the `timestamp` that every
  other error has.
- A field is required only if the server never returns null for it. Null today: `ProductResponse.description` and
  `category`, `ShippingAddress.state` and `postalCode`, `AuditEntryResponse.author`.
- Request bodies keep their required fields.
- `openapi.yaml` is generated, never edited.

### Task 1: Say JSON

- [x] Test: no answer is described as `*/*`; the three plain-text endpoints say `text/plain`
- [x] `springdoc.default-produces-media-type`, `@ApiResponse` on the plain-text endpoints

### Task 2: One description for errors

- [x] Test: every 4xx answer is JSON with the schema `ApiError`; the login's 429 has a `timestamp`
- [x] `OpenApiCustomizer` in `OpenApiConfig`, `ApiErrorBody` for the 429

### Task 3: The profile has a type

- [x] Test: `GET /auth/me` is described by `UserProfileResponse`, with the same four fields as before
- [x] Record `UserProfileResponse` instead of a map

### Task 4: Required fields

- [x] Test: every field of every answer is required, except the five that can be null
- [x] `requiredMode = REQUIRED` in the response records

### Task 5: Contract and documentation

- [x] Generate the contract, `CHANGELOG.md`, `README.md`, `AGENTS.md`
