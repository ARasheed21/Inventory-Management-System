# Automatic refunds, requested once

## Status

Accepted. Continues [payments through Paymob](2026-12-29-paymob-payments.md).

## Context

Money can arrive for an order that is cancelled, already paid, or has another amount. The customer must get it back
without anyone having to notice. Paymob's refund call can time out after the refund was made, and its documentation
names no key that would make a repeated call harmless.

## Decision

- **A job works through `payment_transactions`** whose `next_refund_check_at` has passed. The callback only records that
  a refund is due, so Paymob gets its answer at once.
- **Look first.** Before every step the job asks Paymob whether the transaction was refunded already, perhaps by hand.
- **Save, then ask.** `REQUESTED` is saved under a lock before Paymob is called. A crash, a timeout or a second server
  therefore cannot lead to a second request.
- **Ask again only after a clear refusal**: an answer 4xx, or `success: false`. Everything else is unknown, and is only
  looked up.
- **`REFUNDED` is only what Paymob's lookup confirms**, not what the refund call answered.
- **After about a day it is `STUCK`** and logged as an error. It is still looked up once a day, so that a refund by hand
  in Paymob's dashboard is noticed.
- **What arrived goes back**, not the price of the order.

## Consequences

- If the server stops between saving and asking, the customer waits until an admin makes the refund. That is rarer and
  less bad than paying back twice.
- A payment that was only partly refunded by hand does not count as refunded. Paymob refuses the whole amount then, and
  it ends as `STUCK`.
- Paymob takes refunds out of the account's balance. With too little in it, they are refused and tried again for a day.
- Paid orders are not refunded: they cannot be cancelled.
