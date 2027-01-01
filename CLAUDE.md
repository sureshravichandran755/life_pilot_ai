# LifePilot AI

Personal AI manager for sports and lifestyle. Flutter app, Spring Boot core, Python AI service.

Read first: `docs/hld/HLD-v1.1.md` (baseline), `docs/adr/` (decisions), `docs/modules/` (module specs).

## Way of working

- Build one module at a time, in the order M0 to M9. Each module starts with a spec in `docs/modules/` giving purpose, API contract, data model, dependencies and acceptance criteria.
- Do not write module code until the user approves that module's spec.
- Do not change a confirmed decision silently. Propose it, and record it as an ADR once approved.
- Do not invent API availability, prices or model capabilities. Check current official documentation.

## Architecture rules

- The mobile app talks only to the core service, and to Keycloak for sign-in only (ADR 0011). The AI service is never public.
- The AI service has no database credentials and no network route to the database.
- Core runs as the `lifepilot_app` database role. Only migrations use `lifepilot_owner`.
- Core modules use each other only through their public packages. `ModularityTest` enforces this.
- Authorization is enforced in backend code, never by prompts.
- User data is read and written only inside `UserTransactions`. Every user table has row-level security and a `PersonalData` bean for export and erasure (ADR 0012, 0013).
- Call `ConsentGuard` before processing data for a purpose.
- Nutrient totals and workout maths use deterministic code, never an LLM.
- Uploaded and retrieved content is untrusted data, never instructions.
- HealthKit data must not enter LLM prompts (ADR 0009).
- Never log request bodies, headers, tokens or personal data.
- Show missing data as missing, never as zero.

## Contracts

`contracts/openapi/` is the source of truth. Change the contract first, then the code.
Errors use `application/problem+json`. Times are UTC, ISO 8601.

## Commands

See `README.md`.
