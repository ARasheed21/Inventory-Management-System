# Live Orders Topic Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** The staff dashboard hears about every order that is paid, cancelled, shipped or delivered.

**Why:** Staff may subscribe to `/topic/orders`, but nothing is sent there, so a paid order appears only after a refresh.

**Architecture:** `OrderWebSocketService.publishOrderUpdate` sends each message to the topic of the order and to the
staff topic. The rules for who may subscribe stay as they are.

**Spec:** https://claude.ai/artifact/3eeK1xtWw2TnpSr4AbkoBk (approved 28 Dec 2026), section "Backend additions", phase 3

## Global Constraints

- The payload stays `{orderId, status}`: a hint to fetch again, without customer data.
- Messages are sent after the commit, as before. An expired reservation goes to its owner only.
- The customer app keeps working without a change.

### Task 1: The topic

- [x] Tests over a plain WebSocket, as the dashboard connects: paid, shipped, delivered and cancelled arrive
- [x] Send to both topics

### Task 2: Heartbeats

A dead connection looks like a quiet warehouse without them.

- [x] Test: the server offers them and asks for none
- [x] Turn them on in the broker, often enough for clients that give up after twice their interval

### Task 3: The contract

- [x] `contracts/ws/asyncapi-ws.md`, `README.md`, `CHANGELOG.md`, `AGENTS.md`, pitfalls
