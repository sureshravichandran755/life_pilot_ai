# M0: Foundation

| | |
|---|---|
| **SCALE phase** | Setup |
| **Status** | Built, except for the GitHub Actions run (see section 13). |
| **Date** | 1 January 2027 |
| **Depends on** | Nothing |
| **Needed by** | Every later module |

## 1. Purpose

Create a repository where all three parts of LifePilot AI (mobile app, core backend, AI service) build, run together and are tested automatically, before any product feature exists.

M0 proves one path end to end: the mobile app calls the core backend, which checks its database and the AI service, and the app shows the result.

## 2. Scope

**In scope**

- Git repository, folder structure and contributor instructions
- Core backend, AI service and mobile app, each with one working endpoint or screen
- PostgreSQL with migrations and separate owner and runtime roles
- Local environment started with one command
- Automated checks on every change, including an iOS compile
- API contracts, error format, request tracing and safe logging
- Decision records, and HLD v1.1 containing the changes you approved

**Out of scope**

| Item | Arrives in |
|---|---|
| Sign-in, users, consent, service-to-service authentication | M1 |
| App navigation, design system, languages | M2 |
| Job queue table, Redis | The first module that needs each |
| LLM calls, MCP, LangGraph, skills | M5 |
| Object storage, embeddings | M6 |
| Cloud deployment | Before the pilot, once a provider is chosen |

Empty folders and placeholder modules are not created in advance.

## 3. Design

```text
Mobile app ──HTTP──> Core backend ──HTTP──> AI service
                          │
                          v
                     PostgreSQL
```

Rules that M0 establishes and tests:

1. **The mobile app only talks to the core backend.** The AI service is never public.
2. **The AI service cannot reach the database.** It has no credentials, and the container networks give it no route.
3. **The core backend runs as a restricted database role** that cannot change the schema or bypass row-level security. M1 relies on this for user isolation.
4. **Backend modules use each other only through their public interfaces.** A test fails the build otherwise.
5. **Logs never contain request bodies, tokens or secrets.**

### Files created

```text
Life_Pilot_AI/
├── README.md                  # setup and daily commands
├── CLAUDE.md                  # project rules for Claude sessions
├── compose.yaml               # local stack
├── .env.example               # names and local-only values, no real secrets
├── .gitignore  .gitattributes  .editorconfig
├── apps/mobile/               # Flutter: one status screen
├── services/core/             # Spring Boot: "system" module only
├── services/ai/               # FastAPI: health and info only
├── contracts/openapi/         # core.yaml, ai.yaml
├── infra/                     # database roles, full-stack test
├── docs/hld/                  # v1.0 original, v1.1 with approved changes
├── docs/adr/
├── docs/modules/
└── .github/workflows/
```

### Versions

Release versions were read from the official release feeds on 1 January 2027. Exact versions are locked in the build files.

| Component | Version | Note |
|---|---|---|
| Java | 21 LTS | Already installed |
| Spring Boot | 4.2.1 | |
| Spring Modulith | 2.2.0 | Proposed for the module boundary test; compatibility with Boot 4.2 to be confirmed first. Fallback: ArchUnit |
| Gradle | 9.9.4 | Runs through the wrapper, so no separate install. The Android project uses its own 9.5.0, set by Flutter |
| Python | 3.12, managed by uv | Already installed |
| FastAPI | 0.170.9 | |
| PostgreSQL + pgvector | `pgvector/pgvector:0.8.7-pg18` | Chosen over 1.0.0, which is under a month old. The extension is not enabled until M6 |
| Flutter / Dart | 3.50.4 / 3.14.4 | Flutter 3.50 deprecates the bundled Material library, so the app starts on `material_ui` |

## 4. API contract

Contracts are written first, in `contracts/openapi/`. Tests check that each service matches its contract.

**Core backend** (port 8080)

| Endpoint | Returns |
|---|---|
| `GET /health/live` | `200` if the process is running |
| `GET /health/ready` | `200` if the database is reachable, otherwise `503` |
| `GET /api/v1/system/info` | Version and the state of each component |

```json
{
  "service": "core",
  "version": "0.1.0",
  "components": { "database": "up", "ai": "down" }
}
```

If the AI service is down, `/health/ready` still returns `200` and the app keeps working. Logging and dashboards must not depend on AI availability.

**AI service** (port 8000, internal)

| Endpoint | Returns |
|---|---|
| `GET /health/live` | `200` if the process is running |
| `GET /health/ready` | `200` if it can accept work |
| `GET /v1/system/info` | Service name and version |

**Conventions for all later modules**

- Public paths start with `/api/v1`. Breaking changes need a new version.
- Errors use the standard `application/problem+json` format (RFC 9457).
- Times are sent in UTC, ISO 8601. The user's time zone is a separate field.
- Every request carries a W3C `traceparent` header, and its trace ID appears in the logs of both services.

## 5. Data model

There are no product or user tables in M0.

| Item | Purpose |
|---|---|
| `lifepilot_owner` role | Runs migrations only |
| `lifepilot_app` role | Used by the running core backend; cannot alter the schema or bypass row-level security |
| Flyway history table | Records which migrations have run |

## 6. Automated checks

| Check | Runs on |
|---|---|
| Core: build, format, tests against a real PostgreSQL | Every pull request |
| AI service: format, type check, tests | Every pull request |
| Mobile: format, analysis, tests, Android debug build | Every pull request |
| Contracts: valid, and both services match them | Every pull request |
| Secret scan and dependency vulnerability scan | Every pull request |
| Full stack starts and the end-to-end path works | Every pull request |
| iOS compile without signing, on a macOS runner | Merges to `main` |

Independent jobs run in parallel. The iOS job runs only on `main` because macOS runners cost more. It proves the app compiles for iOS. It does not replace testing on an iPhone.

## 7. Decision records

Written in M0 to capture what you approved:

| ADR | Decision |
|---|---|
| 0001 | One monorepo |
| 0002 | Modular Spring Boot core plus one Python AI service |
| 0003 | The AI service has no database access and uses MCP tools from the core |
| 0004 | pgvector for the MVP, behind a retrieval interface; Qdrant later if needed |
| 0005 | PostgreSQL job queue instead of Kafka for the MVP |
| 0006 | Specialists are skills under one orchestrator |
| 0007 | Safety checks run before the model, at tool calls and on output |
| 0008 | India first, users aged 18 and over |
| 0009 | Basic read-only HealthKit and Health Connect sync in the MVP; HealthKit data stays out of LLM prompts until Apple's rules are clarified |
| 0010 | Digital PDFs and text only in the MVP; lab values stored, not interpreted |

## 8. Acceptance criteria

| # | Criterion | Verified by |
|---|---|---|
| 1 | On a PC with the prerequisites, `docker compose up --build` starts PostgreSQL, core and AI | Run from a fresh clone |
| 2 | The Android app shows core, database and AI as up | Emulator or phone |
| 3 | With the AI service stopped, the app shows AI as down, and core stays ready | Automated test and manual check |
| 4 | With the database stopped, `/health/ready` returns `503` | Automated test |
| 5 | The AI container cannot connect to PostgreSQL | Automated test |
| 6 | The runtime database role cannot create or alter tables | Automated test |
| 7 | A deliberate module boundary violation fails the build | Automated test |
| 8 | One request has the same trace ID in core and AI logs | Automated test |
| 9 | A secret sent in a header or body does not appear in the logs | Automated test |
| 10 | All checks in section 6 pass, including the iOS compile | GitHub Actions |

## 9. Implementation order

Each step is a separate, reviewable change.

1. Repository basics, decision records, HLD v1.1
2. Contracts, core backend, database
3. AI service and the core-to-AI call
4. Mobile status screen
5. GitHub Actions and a fresh-clone check

## 10. Prerequisites on this PC

| Item | Status on 1 January 2027 | Needed for |
|---|---|---|
| Java 21, Python 3.12, uv, Git, WSL 2 | Installed | |
| Android Studio and SDK | Installed | |
| Docker Desktop | Missing; 4.103.0 is available through winget | Steps 2 to 5 |
| Flutter 3.50.4 | Missing | Step 4 |
| Git name and email | Not set | First commit |
| Private GitHub repository | Not created yet, as far as I know | Step 5 |

**Android SDK path.** The SDK is under `C:\Users\Suresh R\...`. The space in that path is a known cause of Android native build failures. The plan is to install a second SDK copy at `C:\Android\Sdk` and leave the existing one untouched for your other projects. Flutter would go in `C:\dev\flutter`.

**Memory.** The PC has 16 GB. Running Docker, Android Studio and an emulator together will be tight, so a physical Android phone is recommended for testing.

**Docker licence.** Docker Desktop is free for companies with fewer than 250 employees and under $10 million in annual revenue. Larger companies need a paid plan.

## 11. Risks

| Risk | Response |
|---|---|
| Spring Boot 4.2 is recent, so some libraries may lag | Confirm compatibility in step 2; fall back to 4.1, supported until about July 2027 |
| No Mac confirmed | The iOS compile runs in GitHub Actions. An iPhone and an Apple Developer account are needed by M7 |
| Two backend languages for a small team | Revisit ADR 0002 before step 2 if the team is one developer stronger in Python |

## 12. Assumptions to confirm

1. No Mac is available for now.
2. The code is hosted in a private GitHub repository.
3. The temporary app ID is `com.lifepilot.app`. It can change until the first store release, then it is permanent.
4. Java plus Python suits the team.

## 13. Progress

As of 1 January 2027. Nine of the ten criteria pass. The last one needs a GitHub repository.

| # | Criterion | Result |
|---|---|---|
| 1 | Fresh clone starts with one command | Passed |
| 2 | Android app shows core, database and AI as up | Passed on an Android 14 emulator. Not tested on a physical phone |
| 3 | AI outage: app shows AI as down, core stays ready | Passed on the emulator and on the running stack |
| 4 | Database outage: `/health/ready` returns `503` | Passed on the running stack |
| 5 | AI container cannot reach PostgreSQL | Passed on the running stack |
| 6 | Runtime role cannot change the schema | Passed |
| 7 | Module boundary violation fails the build | Passed |
| 8 | Same trace ID in core and AI logs | Passed on the running stack |
| 9 | Secrets in headers, query strings or bodies stay out of logs | Passed on the running stack |
| 10 | GitHub Actions pass, including the iOS compile | Not run: there is no GitHub repository yet. Every check except the iOS compile was run on this PC and passed |

Notes for this PC:

- Gradle fails with "Unable to establish loopback connection" unless this is set first:
  `JAVA_TOOL_OPTIONS=-Djdk.net.unixdomain.tmpdir=C:/dev/tmp`
- Port 5432 is already used by another program. The stack publishes no database port, so there is no conflict.
- Docker's first start takes several minutes. Interrupting it makes it fail.
- Downloads from GitHub fail often from this network, so the core image is built with the official Gradle image instead of the Gradle wrapper. Keep the two versions the same.
- Android toolkit packages must be installed with `android sdk install`. The older `sdkmanager` splits names such as `ndk;28.2.13676358` on Windows and fails.
- The existing Pixel 6 emulator (Android 17, 2 GB) is too slow here. A small Android 14 test device is in `C:\dev\avd`. To start it, in PowerShell:

  ```powershell
  $env:ANDROID_AVD_HOME='C:\dev\avd'; $env:ANDROID_HOME='C:\Android\Sdk'; C:\Android\Sdk\emulator\emulator.exe -avd lifepilot_test
  ```
