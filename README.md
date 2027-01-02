# LifePilot AI

A personal AI manager for sports and everyday lifestyle, on Android and iOS.

**Status:** Modules 0 and 1. The backend has accounts, consent, data export and account deletion. The app still shows only a status screen; sign-up screens come with module 2.

| Folder | Contents |
|---|---|
| `apps/mobile` | Flutter app |
| `services/core` | Spring Boot backend: data, identity, authorization |
| `services/ai` | Python AI service, called by core only |
| `contracts/openapi` | API contracts, the source of truth |
| `infra` | Database and Keycloak setup, and the end-to-end test |
| `docs` | HLD, decision records and module specs |

## Run the backend

You need Docker Desktop. From the repository root:

```
docker compose up --build
```

Then open http://localhost:8080/api/v1/system/info. To stop it, run `docker compose down`. Your local data is kept.

The first start takes a few minutes. These are reachable from your PC only:

| Address | What |
|---|---|
| http://localhost:8080 | Core |
| http://localhost:8081 | Keycloak. The admin console's local user is `admin`, password `local-admin` |
| http://localhost:8025 | Test mailbox that catches every email the stack sends |

If your local database is older than module 1, add Keycloak's database to it once:

```
docker compose up --detach --wait postgres
docker compose exec postgres sh /docker-entrypoint-initdb.d/02-keycloak.sh
```

To look at the database:

```
docker compose exec postgres psql -U postgres lifepilot
```

## Run the app on Android

You need Flutter 3.50.4 and the Android SDK, in folders whose paths contain no spaces. The SDK needs platform 36 and NDK 28.2.13676358. With the backend running and a phone or emulator connected:

```
adb reverse tcp:8080 tcp:8080
adb reverse tcp:8081 tcp:8081
cd apps/mobile
flutter run
```

`adb reverse` lets the phone reach core and Keycloak on your PC. Run both again after reconnecting the phone.

Sign-in opens in the phone's browser. The emails it sends, such as the link to confirm an address, arrive at http://localhost:8025. Open that link in the phone's browser to continue there.

For other addresses, build with `--dart-define=LIFEPILOT_API_URL=https://...` and `--dart-define=LIFEPILOT_ISSUER_URL=https://.../realms/lifepilot`. A release build accepts only HTTPS.

## Run the checks

| Part | Folder | Command |
|---|---|---|
| Core | `services/core` | `./gradlew check` (needs Docker) |
| Core, fast tests only | `services/core` | `./gradlew test` |
| AI service | `services/ai` | `uv run ruff check .`, `uv run mypy`, `uv run pytest` |
| App | `apps/mobile` | `flutter analyze`, `flutter test` |
| Full stack | repository root | `python infra/smoke/smoke.py` |

To fix formatting: `./gradlew spotlessApply`, `uv run ruff format .` or `dart format lib test`.

The same checks run in GitHub Actions on every pull request. The iOS compile runs after a merge to `main`.
