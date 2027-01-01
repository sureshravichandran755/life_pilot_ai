# Decision records

One file per decision. To change one, add a new record that replaces it.

| ADR | Decision |
|---|---|
| [0001](0001-one-monorepo.md) | Keep everything in one repository |
| [0002](0002-core-and-ai-services.md) | Modular Spring Boot core plus one Python AI service |
| [0003](0003-ai-service-has-no-database-access.md) | The AI service has no database access |
| [0004](0004-pgvector-for-mvp.md) | Use pgvector for the MVP |
| [0005](0005-postgresql-job-queue.md) | Use a PostgreSQL job queue instead of Kafka |
| [0006](0006-specialists-are-skills.md) | Specialists are skills under one orchestrator |
| [0007](0007-safety-checks-at-three-points.md) | Run safety checks at three points |
| [0008](0008-india-first-adults-only.md) | Launch in India first, for adults only |
| [0009](0009-wearables-in-mvp.md) | Basic wearable sync in the MVP |
| [0010](0010-document-scope-in-mvp.md) | Digital PDFs and text only in the MVP |
| [0011](0011-keycloak-for-identity.md) | Keycloak for identity, used through OpenID Connect |
| [0012](0012-row-level-security.md) | User isolation enforced by PostgreSQL |
| [0013](0013-deletion-and-retention.md) | Erase on deletion, with a locked copy for one year |
| [0014](0014-app-sign-in-and-session.md) | How the app signs in and keeps its session |
| [0015](0015-optional-profile-and-modes.md) | The profile is optional, and mode is a setting |
| [0016](0016-app-navigation-and-state.md) | Navigation and state packages for the app |
