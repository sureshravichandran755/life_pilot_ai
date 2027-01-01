# ADR 0007: Run safety checks at three points

**Status:** Accepted, 1 January 2027

## Context

The HLD v1.0 diagram shows guardrails only after the models. An emergency message must not depend on a model's judgement.

## Decision

Check before the model runs (urgent symptoms, self-harm, injection), at every tool call (authorization, arguments) and on the output. Urgent cases get fixed, reviewed responses.

## Consequences

Safety checks must ship with the first AI feature in M5, in every supported language, with a test set that blocks release on failure.
