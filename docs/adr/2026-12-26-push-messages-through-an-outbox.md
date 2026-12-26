# Push messages through an outbox and plain HTTP

## Status

Accepted

## Context

Customers should hear about their orders while the app is closed. On Android that goes through Firebase Cloud Messaging
(FCM). Google can be slow or unreachable, and an order must neither wait for it nor lose its message.

## Decision

- **The message is saved in the transaction that changes the order**, in `push_messages`, one row for each phone. A job
  sends the rows every 5 seconds, outside of any transaction.
- **A phone belongs to a login.** `push_devices` hangs on `login_sessions`, so a logout deletes the phone and everything
  that still waits for it. The access token names its login with the claim `sid`.
- **The next message is read just before it is sent**, and only if it is still true: a reminder for an order that was
  paid meanwhile is left out.
- **When Google is busy, all messages wait**, from 10 seconds up to a minute, or as long as Google asks for (at most 10
  minutes). A message that failed goes behind the others, so it cannot hold them up.
- **FCM is called with `RestClient`**, and `google-auth-library-oauth2-http` signs in. The Firebase Admin SDK was
  rejected: it adds 115 files (67 MB) for one HTTP call.
- **Phones are addressed by Firebase installation id.** Google has deprecated registration tokens.

Sending right after the commit without a table was rejected, because a restart or a short outage would lose messages.

## Consequences

- A crash between sending and saving can send a message twice. Both have the order as their tag, so the phone shows one.
- Two servers would both send every message. Before running more than one, the job must claim its rows.
- Messages arrive up to 5 seconds later than they could, and the payment reminder up to a minute.
- Without a key the messages are only logged, so development and tests need no Google account.
