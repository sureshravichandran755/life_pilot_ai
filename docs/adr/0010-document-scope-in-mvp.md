# ADR 0010: Digital PDFs and text only in the MVP

**Status:** Accepted, 1 January 2027

## Context

HLD v1.0 puts documents in Phase 1 but OCR in Phase 2. India's medical device guidance is judged function by function, and explaining lab results may fall under it.

## Decision

The MVP accepts text and digital PDFs. Lab values are extracted, confirmed by the user and stored, but not interpreted.

## Consequences

Photographed and scanned reports are rejected with a clear message. Interpretation needs a regulatory opinion first.
