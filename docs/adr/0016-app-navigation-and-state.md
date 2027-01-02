# ADR 0016: Navigation and state in the app

**Status:** Accepted, 1 January 2027

## Context

The app grows from one screen to many. Session and profile are needed almost everywhere.

## Decision

Use `go_router` for navigation and `flutter_riverpod` for shared state. Each feature has its own folder. One shared client adds the token and trace ID and turns problem responses into typed errors.

## Consequences

Two dependencies to keep current. State that only one screen needs stays in that screen.
