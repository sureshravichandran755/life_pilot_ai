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

On Android, the main screen must not have an empty `taskAffinity`, which Flutter's template sets. With it, the result of a sign-in that ends in another browser tab, for example after the link in the confirmation email, is lost.

That setting partly protects against malicious apps that place their own screen over ours ([StrandHogg](https://developer.android.com/privacy-and-security/risks/strandhogg)). Android 11 and newer prevent this themselves. Android 7 to 10, which the app still supports, do not. Requiring Android 11 would close the gap. This is open and must be decided before the pilot.

Users leave the app for a moment to sign in. If the network drops while a session is being renewed, the user may have to sign in again. The link back to the app uses a custom address until there is a domain for verified HTTPS links.
