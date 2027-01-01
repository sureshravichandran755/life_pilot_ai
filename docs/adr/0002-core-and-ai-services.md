# ADR 0002: Modular Spring Boot core plus one Python AI service

**Status:** Accepted, 1 January 2027

## Context

HLD v1.0 left service boundaries open. Many small services would add cost before there is any scale to justify them.

## Decision

Run two backend services. The Java core owns data, identity, consent and authorization, and is split into modules inside one deployable. The Python service owns orchestration, model access and ingestion.

## Consequences

Two languages to maintain. The user confirmed Java plus Python on 1 January 2027. Core modules can be split out later if load requires it.
