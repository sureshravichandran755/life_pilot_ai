# ADR 0009: Basic wearable sync in the MVP

**Status:** Accepted, 1 January 2027

## Context

HLD v1.0 places HealthKit and Health Connect in Phase 1 (section 8.2) and Phase 2 (section 13). Apple also restricts sharing HealthKit data with third parties, and whether sending it to an external LLM is allowed is unconfirmed.

## Decision

M7 adds read-only sync of steps, workouts and sleep. Every record carries its source. HealthKit data stays out of LLM prompts until Apple's rules are clarified, and is shown through deterministic charts.

## Consequences

The AI Manager cannot discuss HealthKit data at first. Garmin and Google Health stay out of the MVP.
