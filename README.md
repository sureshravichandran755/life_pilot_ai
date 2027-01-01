# LifePilot AI

A personal AI manager for sports and everyday lifestyle, on Android and iOS.

**Status:** Module 0 (foundation). There are no product features yet. The app shows one status screen.

| Folder | Contents |
|---|---|
| `apps/mobile` | Flutter app |
| `services/core` | Spring Boot backend: data, identity, authorization |
| `services/ai` | Python AI service, called by core only |
| `contracts/openapi` | API contracts, the source of truth |
| `infra` | Database setup and the end-to-end test |
| `docs` | HLD, decision records and module specs |

## Run the backend

You need Docker Desktop. From the repository root:

```
docker compose up --build
```

Then open http://localhost:8080/api/v1/system/info. To stop it, run `docker compose down`. Your local data is kept.

Only core is reachable from your PC. To look at the database:

```
docker compose exec postgres psql -U postgres lifepilot
```

## Run the app on Android

You need Flutter 3.50.4 and the Android SDK, in folders whose paths contain no spaces. The SDK needs platform 36 and NDK 28.2.13676358. With the backend running and a phone or emulator connected:

```
adb reverse tcp:8080 tcp:8080
cd apps/mobile
flutter run
```

`adb reverse` lets the phone reach core on your PC. Run it again after reconnecting the phone.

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
