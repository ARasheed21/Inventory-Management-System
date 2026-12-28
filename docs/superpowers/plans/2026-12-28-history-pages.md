# History Pages Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** The staff dashboard can show who changed a product or an order, from what to what, and a list of all orders
that is always current.

**Why:** Every reservation, payment and release adds an entry to the history of a product, so the full list grows with
every sale. And staff hear nothing about new orders and orders that were not paid in time.

**Architecture:** `AuditHistoryController` pages the Envers query and adds the values before each change.
`OrderEventWebSocketListener` sends two more events, to the staff topic only.

**Spec:** https://claude.ai/artifact/3eeK1xtWw2TnpSr4AbkoBk (approved 28 Dec 2026), section "Backend additions", phase 5.
The two live messages are not in it. Story 46 (order changes in real time) needs them.

## Global Constraints

- The history of an order stays a list, oldest first: an order changes at most four times.
- The value before the last change of a page is on the next page, so the server adds it.
- Page and size are moved inside their limits, as in the order lists.
- Customers get the same live messages as before.

### Task 1: Pages of the product history

- [x] Tests: order, total, empty page, limits, values before, description
- [x] `AuditHistoryPage`, `previous`

### Task 2: Live messages for the staff

- [x] Tests: placed and expired orders arrive on `/topic/orders`, and nowhere else
- [x] `publishToStaff`

### Task 3: The contract

- [x] `openapi.yaml`, `ws/asyncapi-ws.md`, `README.md`, `CHANGELOG.md`, gap report
