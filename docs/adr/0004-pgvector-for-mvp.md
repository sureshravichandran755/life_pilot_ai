# ADR 0004: Use pgvector for the MVP

**Status:** Accepted, 1 January 2027

## Context

HLD v1.0 names Qdrant. A second data store would need its own user isolation, backup and deletion.

## Decision

Store embeddings in PostgreSQL with pgvector, behind a retrieval interface owned by the core.

## Consequences

Isolation and deletion are handled once. Revisit Qdrant if measured retrieval latency or volume exceeds what PostgreSQL can serve.
