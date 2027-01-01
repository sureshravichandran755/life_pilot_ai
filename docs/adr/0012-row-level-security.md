# ADR 0012: User isolation enforced by PostgreSQL

**Status:** Accepted, 1 January 2027

## Context

A forgotten `WHERE user_id = ...` must not expose another user's health data.

## Decision

Every table with user data has row-level security. Each transaction carries the signed-in user's ID, and PostgreSQL returns only that user's rows. Without a user, it returns none. A test fails the build if a table with a `user_id` column lacks this, unless it is on a short reviewed list.

## Consequences

All access to user data must go through `UserTransactions`. Reports across users will need a separate, reviewed path.
