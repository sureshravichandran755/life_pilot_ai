# ADR 0006: Specialists are skills under one orchestrator

**Status:** Accepted, 1 January 2027

## Context

HLD v1.0 lists 11 provisional specialists and says they are logical capabilities, not separate models.

## Decision

One Personal AI Manager runs the workflow. Each specialist is a skill: instructions, allowed tools, data scope and output format. The MVP has Nutrition, Fitness and Lifestyle.

## Consequences

Cheaper and easier to test than independent agents. A skill can become a separate agent later if evaluation shows a benefit.
