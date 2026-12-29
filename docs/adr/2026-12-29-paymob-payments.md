# Payments through Paymob, confirmed by Paymob only

## Status

Accepted. Design: https://claude.ai/artifact/66UTBE8TzBFoNKtpxRr6MB

## Context

The Pay button marked an order as paid without any money moving. Customers now pay in the app through Paymob's SDK. The
app cannot be trusted to say that it was paid, Paymob's message can get lost, and money can arrive when the units are
no longer reserved.

## Decision

- **Only Paymob can make an order paid.** Its callback is signed with HMAC-SHA512 over 20 fields. A job asks Paymob about
  payments without a callback: every minute, less often after 20 minutes, and no more after 24 hours. Both ways end in
  `ConfirmPaymentCommandHandler`.
- **Payments are matched on Paymob's order id.** Our own reference comes back too, but it is not among the signed fields.
- **Two tables.** `payments` has one row for each time a customer starts to pay, `payment_transactions` one for each try
  with a card or wallet. Paymob's transaction id is the key, so a repeated message changes nothing.
- **Money that pays for nothing** (order cancelled, already paid, wrong amount, currency or method) is saved as
  `refund_status = 'DUE'`. It never pays the order.
- **An order keeps its units for up to 3 more minutes while a payment is in progress**, because the customer's bank can
  take a while. As long as the order is pending, its units are reserved, so a payment counts whatever the time.
- **Calls to Paymob happen outside of transactions**, with `RestClient`. Open-in-view is off, because it kept a
  connection for the whole request.
- **The module lives in this application**, because paying changes the order and its stock in one transaction.
- **Simulated payments exist only in the development profiles.** Elsewhere the application does not start without keys.
- **`recipientName` and `phone` are optional in the address** until the customer app sends them. Paymob needs both, so a
  payment without them is refused.

Paymob's plugin for AI tools also connects its live account server, which can move money. It was left out.

## Consequences

- Until refunds are automatic, someone must refund `DUE` transactions in Paymob's dashboard. No live keys before that.
- Paymob does not document how it signs an empty field, so `PaymobCallbacks` accepts the three likely ways.
- Paymob's lookup returns only the latest transaction of a payment, and its answer when nobody paid yet is not
  documented; 404 is taken as "not paid". Both must be checked with test keys.
- Two servers would both ask about every payment. That is harmless, but wasteful.
- Paymob gets the recipient's name, phone and address, and the customer's email.
