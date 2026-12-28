# One Order for Fulfillment Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A warehouse worker can open one order, so that the packing page of the staff dashboard survives a reload.

**Why:** `GET /orders/{id}` answers 404 to a worker, because only the owner and admins may open an order there.

**Architecture:** One query and one handler next to the fulfillment queue. Both use the same list of visible statuses.

**Spec:** https://claude.ai/artifact/3eeK1xtWw2TnpSr4AbkoBk (approved 28 Dec 2026), section "Backend additions", phase 2

## Global Constraints

- WAREHOUSE and ADMIN only. `GET /orders/{id}` keeps its ownership rule.
- Only orders that the queue can list: PAID, SHIPPED, DELIVERED. Others are 404, like unknown ids.
- `openapi.yaml` is generated, never edited.

### Task 1: The endpoint

- [x] Tests: staff open a paid, shipped and delivered order; pending, cancelled and unknown orders are 404; a customer
      gets 403 and an anonymous caller 401
- [x] `GetFulfillmentOrderQuery`, `GetFulfillmentOrderQueryHandler`, `GET /fulfillment/orders/{id}`

### Task 2: The contract

- [x] Describe the 404 and 409 answers of `/ship` and `/deliver`, which the dashboard handles
- [x] Export the contract, `README.md`, `CHANGELOG.md`, gap report
