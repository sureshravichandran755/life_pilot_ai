# ADR 0015: The profile is optional, and mode is a setting

**Status:** Accepted, 1 January 2027

## Context

The HLD wants one account that can switch between Normal User and Player, and a profile that grows only when needed. App stores do not allow requiring personal information that the app does not need.

## Decision

Mode is a setting on the profile. It changes what the app shows, never what the user may access. The profile has its own consent purpose, `profile`. Without it, the app works as Normal User. Player needs at least one sport. No rule depends on a particular sport.

Health data, including the Body Condition Profile, is not part of this profile. It starts in M3 with its own consent.

## Consequences

Every feature must work without a profile. Withdrawing the consent erases the profile.
