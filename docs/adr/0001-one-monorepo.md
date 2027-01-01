# ADR 0001: Keep everything in one repository

**Status:** Accepted, 1 January 2027

## Context

The app, two services and their API contracts change together.

## Decision

Use one repository with `apps/`, `services/`, `contracts/`, `infra/` and `docs/`. Folders are created when first needed.

## Consequences

A contract change and the code using it land in one review. CI needs separate jobs per component.
