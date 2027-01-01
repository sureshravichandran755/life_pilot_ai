# ADR 0011: Keycloak for identity

**Status:** Accepted, 1 January 2027

## Context

No cloud provider is chosen yet, and account data is better kept in India. Firebase Authentication runs only in the United States. Amazon Cognito has a Mumbai region but ties sign-in to AWS and cannot run on a developer PC.

## Decision

Run Keycloak ourselves, with email and password first. The core relies only on standard OpenID Connect tokens. The app contacts Keycloak directly to sign in, and for nothing else.

## Consequences

We host and patch Keycloak, and it needs about 1 GB of memory. Another provider can replace it later, though users might have to reset their passwords. Adding Google sign-in later means also offering an option that meets App Store guideline 4.8.
