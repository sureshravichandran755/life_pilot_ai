# ADR 0014: How the app signs in and keeps its session

**Status:** Accepted, 1 January 2027

## Context

The app must not handle passwords (ADR 0011). Keycloak accepts each refresh token only once.

## Decision

- Sign in through the phone's browser with PKCE, and always ask for the password (`prompt=login`).
- Show the privacy notice before the browser opens, because Keycloak collects the email address.
- Keep the access token in memory. Keep the refresh token encrypted on the device and out of backups.
- Renew the session in one place, one renewal at a time. Only a refusal from Keycloak ends the session, never a network failure.

## Consequences

Users leave the app for a moment to sign in. If the network drops while a session is being renewed, the user may have to sign in again. The link back to the app uses a custom address until there is a domain for verified HTTPS links.
