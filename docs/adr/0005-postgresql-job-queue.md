# ADR 0005: Use a PostgreSQL job queue instead of Kafka

**Status:** Accepted, 1 January 2027

## Context

HLD v1.0 left Kafka open. The MVP needs reliable background jobs, not event streaming.

## Decision

Use a PostgreSQL job table with retries, backoff and a dead-letter state. It is added by the first module that needs it.

## Consequences

No extra infrastructure, and jobs commit in the same transaction as data. Revisit if throughput becomes a bottleneck.
