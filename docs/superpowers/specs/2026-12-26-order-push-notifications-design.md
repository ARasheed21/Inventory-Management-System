# Push notifications for orders (backend)

Approved by Ahmed on 26 December 2026. The whole design, with the phone and the kit:
https://claude.ai/artifact/HqbUjgcCJeo5DMhaUsGyV2

## Goal

A customer hears about their order while the app is closed. Three messages, each of which opens its order:

| Type | Sent when | Useful until |
| --- | --- | --- |
| `PAYMENT_REMINDER` | an unpaid order has less than 5 minutes left | the reservation ends |
| `ORDER_SHIPPED` | the order is shipped | 3 days later, or it is delivered |
| `ORDER_DELIVERED` | the order is delivered | 3 days later |

## Design

- `PUT /devices/current` gives this login the push address of its phone (a Firebase installation id), and
  `DELETE /devices/current` takes it away. The access token names its login with the claim `sid`.
- `push_devices` has one row per login and hangs on `login_sessions`; `push_messages` hangs on `push_devices`. A logout
  therefore deletes the device and everything that still waits for it.
- Messages are saved in the transaction that changes the order, and sent afterwards by a job. An order never waits for
  Google, and a restart loses nothing.
- The sender leaves out messages that the order has overtaken, such as a reminder for an order that is paid.
- Google busy or unreachable: wait, longer each time, and try again. Address gone: delete the device. Message refused:
  log it and drop it.
- Without a Google key nothing is sent, and the log shows the type of each message.
- No name, address, product or price in a message, and neither the push address nor the order id in the log.
