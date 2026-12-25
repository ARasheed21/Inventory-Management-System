# Login sessions with refresh tokens that work once

## Status

Accepted. Extends [2026-08-24-self-issued-jwt-with-persistent-accounts.md](2026-08-24-self-issued-jwt-with-persistent-accounts.md),
which had no way to take a token back.

## Context

Logging out only made the app forget its tokens. A stolen refresh token worked for 7 days, and every refresh made a new
one while the old one stayed valid, so a thief could stay logged in forever.

## Decision

- **One row in `login_sessions` per login**, with the id of the refresh token that continues it.
- **A refresh token works once.** If an older one comes back, the session ends for everyone who holds a token of it.
- **The previous token is accepted for 30 more seconds** and is answered with the current token again. A phone that lost
  the answer, or refreshed twice at once, stays logged in.
- **`POST /auth/logout` deletes the session** and always answers 204.
- Access tokens are not checked against the session.

Checking the session on every request was rejected: it costs a database query per request to close a gap of at most 15
minutes. A list of blocked tokens was rejected, as it does not notice a stolen token.

## Consequences

- After logout an access token works until it expires, at most 15 minutes. Open WebSocket connections stay open.
- A thief who uses a copied token within the 30 seconds is noticed at the next refresh of either side, not at once.
- Expired sessions of an account are deleted at its next login. Accounts that never return keep theirs.
- Refresh tokens from before this change are refused, so everybody logs in once after the upgrade.
