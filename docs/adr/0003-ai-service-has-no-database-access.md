# ADR 0003: The AI service has no database access

**Status:** Accepted, 1 January 2027

## Context

LLM output and uploaded content are untrusted. A prompt injection must not be able to reach another user's records.

## Decision

The AI service gets no database credentials and no network route to PostgreSQL. From M5 it reads and writes user data only through MCP tools exposed by the core, using a short-lived token tied to one user.

## Consequences

Every AI data need requires a core tool, which adds a network call. Authorization and audit stay in one place.
