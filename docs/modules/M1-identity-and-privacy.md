# M1: Identity, consent, audit, export and deletion

| | |
|---|---|
| **SCALE phase** | Setup |
| **Status** | Approved and built 1 January 2027. Waiting for the GitHub checks. |
| **Date** | 1 January 2027 |
| **Depends on** | M0 |
| **Needed by** | Every later module |

## 1. Purpose

Give every user a secure account, keep each user's data separate, and let users control their data. This must exist before any module stores health or fitness information.

M1 is done when tests prove that one user cannot read or change another user's data.

## 2. Decisions for you

Approving this spec approves the recommended option for each.

| # | Decision | Recommended | Main alternative |
|---|---|---|---|
| 1 | Sign-in system | **Keycloak**, run by us (section 4.1) | Amazon Cognito, if you already expect to host on AWS |
| 2 | Sign-in methods | **Email and password** first | Add Google and Apple sign-in now |
| 3 | Data after account deletion | **Erase it from the product at once. Keep a locked copy for one year, then erase that** (section 4.5) | Erase everything at once. Simpler and more private, but appears to conflict with Indian rules from May 2027 |
| 4 | Age check | **User confirms they are 18 or over** | Identity-document check. Stronger, but collects much more sensitive data |

Why email and password first: Apple requires an extra privacy-friendly sign-in option once an app offers Google or similar sign-in. Using only our own sign-in avoids that, and either can be added later.

## 3. Scope

**In scope**

- Sign-up, email verification, sign-in, password reset and sign-out, through Keycloak's own pages
- User records in the core, with isolation enforced by the database
- Consent: versioned notices, granting, withdrawing and backend enforcement
- Audit trail, and a view of it for the user
- Data export and account deletion
- Background job queue, which deletion needs (ADR 0005)
- Proof of identity from the core to the AI service

**Out of scope**

| Item | Arrives in |
|---|---|
| App screens for sign-up, consent, export and deletion | M2 |
| Profile, Player and Normal User modes | M2 |
| Consent purposes for health data, AI, documents and wearables | The module that first needs each |
| Passkeys | Once there is a real domain, because a passkey is tied to one |
| Access for coaches and professionals, family or team accounts | After the MVP |
| Staff admin screens | After the MVP |
| Real email delivery, HTTPS, public deletion web page, breach procedure | Before the pilot (section 10) |

## 4. Design

```text
Mobile app ──(1) sign in, in the system browser──> Keycloak ──> its own database
     │                                                 ^
     │ (2) request + access token                      │ (4) disable or delete an account
     v                                                 │
Core backend ──(3) checks token, user, consent─────────┘
     │    └──(5) request + short-lived service token──> AI service
     v
PostgreSQL (each row visible only to its owner)
```

The app talks to Keycloak only to sign in. All product data still goes through the core. This is a small exception to the rule that the app talks only to the core, and `CLAUDE.md` will say so.

### 4.1 Sign-in system

| | Keycloak (recommended) | Amazon Cognito | Firebase Authentication | Built by us |
|---|---|---|---|---|
| Location of user data | Wherever we host it | Mumbai region available | United States only | Wherever we host it |
| Licence or usage fee | None; we pay for hosting | Free for the first 10,000 monthly users on the Essentials plan, then per user | Free for the first 50,000 monthly users with Identity Platform, then per user | None |
| Runs on this PC and in tests | Yes | No, needs an AWS account | Local emulator only | Yes |
| Who runs and patches it | Us | AWS | Google | Us, including all security code |

Keycloak fits because the cloud provider is not chosen yet and health-related accounts are better kept in India. Its cost is memory (its guide gives 1,250 MB as the base for a production instance) and regular security updates.

The core relies only on standard OpenID Connect tokens, so another provider could replace Keycloak later. Existing users might then need to reset their passwords.

### 4.2 Sign-in rules

- OpenID Connect authorization code flow with PKCE, in the system browser. The app never sees the password.
- Access tokens last 5 minutes. Refresh tokens change on every use, and reusing an old one fails.
- A session ends after 30 days without use.
- Email must be verified before the account works.
- Keycloak asks for a password only after the email address is verified.
- Passwords need at least 12 characters and must not be on a list of common passwords. Repeated failures lock sign-in temporarily.
- Export and deletion need a sign-in from the last 10 minutes. Otherwise the core asks for a new one (RFC 9470).
- The core keeps only Keycloak's user ID. The email address lives in Keycloak alone.
- Locally, Keycloak listens on this PC only. In production, its admin console is never public.

### 4.3 User isolation

Three layers, so one mistake does not expose data:

1. **API:** no endpoint accepts a user ID. Everything is under `/me`, and the user comes from the token.
2. **Code:** every database transaction carries the signed-in user's ID.
3. **Database:** PostgreSQL row-level security returns only that user's rows. If no user is set, it returns none.

A test reads the database catalogue and fails the build if any table with a `user_id` column lacks this protection. The only exceptions are a short, reviewed list of system tables.

### 4.4 Consent

- Each **purpose** has its own notice listing the data, the reason and who receives it. Purposes are never bundled.
- M1 defines one purpose, `account`. Later modules add theirs, such as storing health data or sending data to an AI provider.
- Consent is a history that is only added to. It records the purpose, decision, notice version, language and time.
- Withdrawing uses the same call as granting, so it is equally easy.
- A new notice version with a changed purpose asks for consent again.
- Modules must call the consent check before processing. Without consent, the core returns `403`.
- Withdrawing an optional purpose stops processing at once and starts erasing that purpose's data. The purpose can be granted again once that is done. Withdrawing `account` means deleting the account, so the core points to that.

### 4.5 Deletion

1. The user signs in again and confirms. The app states what is erased, what is kept and until when.
2. The account is locked in the same transaction. Every later request is refused, even with a token that has not expired.
3. A background job ends all sessions, writes the locked copy, has each module erase its data, then deletes the Keycloak account. Each step can safely run twice. Failed steps retry, then raise an alert.
4. One year later, a daily job erases the locked copy.

There is no undo period. Signing in again and confirming protects against accidents.

**Why keep a copy?** Two rules pull in opposite directions:

- The Act requires erasure on request, unless another law requires retention (sections 8(7) and 12(3)).
- Rule 8(3) requires personal data, traffic data and processing logs to be kept for at least one year, for specified government purposes. Its example applies this "even if X deletes her account".

The rule takes effect in mid-May 2027. **How much must be kept is a question for a lawyer, especially for health data.** So the design makes it a setting for each type of data, and can erase everything at once if the lawyer agrees.

The same setting applies to data erased after a user withdraws an optional consent.

In M1 the locked copy holds the email address, consent history and audit trail. Keycloak's sign-in log also stays until each entry is a year old, because Keycloak can only expire entries by age, not delete one user's. The running core can add to it but cannot read it. Before any health data goes into it, it must also be encrypted with a key the running system does not hold.

### 4.6 Export

The user gets one JSON file with their account, consents, activity, sign-in history, and the companies that process their data. It is created on request and never stored on the server. From M6, when documents exist, exports become background jobs.

Every module must implement the same interface to export and erase its data. A test fails the build if a user table is not covered.

### 4.7 Audit

- Recorded: registration, consent changes, exports, deletion steps, refused access and, later, AI tool calls.
- Each entry has the user, action, result, time and trace ID. It never holds health values, message text, tokens or email addresses.
- The running core can add entries but cannot change or delete them.
- Entries are erased after one year. Keycloak keeps its own sign-in events for the same period.

### 4.8 Core to AI service

The core signs a token that lasts 60 seconds and is valid only for the AI service. The AI service holds only the public key and refuses other calls, except health checks. M5 builds on this for tokens tied to one user (ADR 0003).

## 5. API contract

Written first in `contracts/openapi/core.yaml`. All calls need an access token unless marked public.

| Endpoint | Purpose | Notes |
|---|---|---|
| `GET /api/v1/privacy/notices` | Current notices and privacy contact | Public |
| `POST /api/v1/registration` | Create the user record | Needs the 18+ confirmation and the `account` notice version |
| `GET /api/v1/me` | Account ID, status, created date | |
| `GET /api/v1/me/consents` | Current decisions and history | |
| `PUT /api/v1/me/consents/{purpose}` | Grant or withdraw | |
| `GET /api/v1/me/activity` | The user's own audit trail | Paged |
| `POST /api/v1/me/export` | Download own data as JSON | Recent sign-in; limited to 5 a day |
| `POST /api/v1/me/deletion` | Delete the account | Recent sign-in; returns `202` with what is kept and until when |

Registration example:

```json
{ "adultConfirmed": true, "noticeVersion": "account-1", "language": "en" }
```

New errors, in the M0 format:

| Status | Type | Meaning |
|---|---|---|
| `401` | `unauthenticated` | Missing, expired or invalid token |
| `401` | `recent-sign-in-required` | The user must sign in again |
| `403` | `registration-required` | Signed in, but registration is not complete |
| `403` | `consent-required` | Names the missing purpose |
| `409` | `notice-outdated` | The notice changed; show the new one |
| `429` | `too-many-requests` | Export limit reached |

`/health/*` and `/api/v1/system/info` stay public because they hold no personal data.

## 6. Data model

| Table | Holds | Running core may |
|---|---|---|
| `users` | ID, Keycloak ID, status, time of 18+ confirmation | Read, add, change status |
| `notices` | Purpose, version, language, text and its hash | Read |
| `consent_events` | User, purpose, decision, notice version, time | Read, add |
| `audit_events` | User, actor, action, result, trace ID, time | Read, add |
| `jobs` | Type, user ID, state, attempts, next run | Read, add, update, remove |
| `retained_records` | Locked copy, deletion date, erase date | Add only |

`users`, `consent_events` and `audit_events` are protected by row-level security. `jobs` and `retained_records` are the reviewed system tables, and no endpoint exposes them.

The core cannot delete consent, audit or retained rows directly. Two narrow database functions do it: one works only for an account being deleted, the other only for rows past their erase date.

Keycloak uses its own database and role on the same PostgreSQL server. The core has no access to it.

## 7. Legal and store requirements

I read the Act, the Rules and the store policies on 1 January 2027. This is an engineering reading, not legal advice.

| Requirement | Source | Response |
|---|---|---|
| Notice stands alone, in plain language, with itemised data and purposes | DPDP Rule 3 | Section 4.4 |
| Withdrawing is as easy as consenting | DPDP Act s. 6(4) | Same API call |
| Notice and consent available in English or any of the Eighth Schedule languages | DPDP Act s. 5(3), 6(3) | Notices support languages from M1. M1 writes English only; **the translations are needed before launch**. The Act lets the government exempt some startups from notice rules; we don't rely on that |
| Summary of data, and who received it | DPDP Act s. 11 | Export |
| Correction | DPDP Act s. 12 | Email change through Keycloak; later modules cover their own data |
| Answer grievances within 90 days, and publish a contact | DPDP Rules 9, 14 | Contact in the notice; handled by email in the MVP |
| Nominate another person | DPDP Act s. 14 | By email in the MVP |
| Keep security logs for one year | DPDP Rule 6 | Section 4.7 |
| Keep personal data and processing logs for at least one year | DPDP Rule 8(3) | Section 4.5, needs a lawyer |
| Report breaches: users without delay, details to the Board within 72 hours | DPDP Rule 7 | Audit trail now, written procedure before the pilot |
| Parental consent for under-18s | DPDP Act s. 9 | Adults only (ADR 0008) |
| Delete the account inside the app | App Store 5.1.1(v), Google Play | API now, screen in M2 |
| Deletion link that works without the app | Google Play | Web page before store submission |
| Say so clearly and get permission before sharing with third-party AI | App Store 5.1.2(i) | Separate purpose, added in M5 |

The Rules were notified on 13 November 2025. Rules 3, 5 to 16, 22 and 23 apply 18 months after publication, so from about 13 to 14 May 2027.

Sources: [DPDP Act](https://www.meity.gov.in/static/uploads/2024/06/2bf1f0e9f04e6fb4f8fef35e82c42aa5.pdf), [DPDP Rules](https://www.meity.gov.in/static/uploads/2025/11/53450e6e5dc0bfa85ebd78686cadad39.pdf), [App Store guidelines](https://developer.apple.com/app-store/review/guidelines/), [Google Play account deletion](https://support.google.com/googleplay/android-developer/answer/13327111), [Keycloak sizing](https://www.keycloak.org/high-availability/single-cluster/concepts-memory-and-cpu-sizing), [Cognito pricing](https://aws.amazon.com/cognito/pricing/), [Firebase pricing](https://firebase.google.com/pricing), [Firebase data location](https://firebase.google.com/support/privacy).

## 8. Acceptance criteria

Each is an automated test unless noted.

| # | Criterion |
|---|---|
| 1 | With two users, neither can read or change the other's data through any endpoint |
| 2 | The same holds in SQL run as the core's database role. With no user set, it returns no rows |
| 3 | The build fails if a user table lacks row-level security or is missing from export and deletion |
| 4 | Expired, altered, wrong-issuer and wrong-audience tokens all get `401` |
| 5 | An account with an unverified email cannot use the API |
| 6 | Registration is refused without the 18+ confirmation or the current notice |
| 7 | A module call without consent gets `403`, and the next call after withdrawal is refused |
| 8 | The core cannot change or delete consent and audit entries |
| 9 | The export contains everything stored about the user and nothing about anyone else |
| 10 | Export and deletion are refused without a recent sign-in |
| 11 | After a deletion request, a token that has not expired is refused at once |
| 12 | After the job runs, no live table refers to the user and the Keycloak account is gone. Only the locked copy, with the right erase date, and the expiring sign-in log remain |
| 13 | Deletion completes after Keycloak is stopped partway through and restarted |
| 14 | The daily job erases locked copies past their date and no others |
| 15 | The AI service refuses calls without a valid core token |
| 16 | Emails, passwords and tokens never appear in core or AI logs |
| 17 | The full path works on the running stack: sign up, verify email, sign in, register, export, delete |
| 18 | All M0 criteria still pass |

## 9. Implementation order

Each step is a separate, reviewable change.

1. Decision records and API contract
2. Keycloak and a local test mailbox in the stack
3. Token checks, registration and user isolation
4. Consent and audit
5. Export
6. Job queue, deletion and the one-year erase job
7. Core-to-AI token, then the full-stack test

Versions checked on 1 January 2027: Keycloak 26.8.4, which supports our PostgreSQL 18, and Mailpit 1.35.1 for the local test mailbox. Nothing new needs installing on this PC.

**Decision records to write after approval**

| ADR | Decision |
|---|---|
| 0011 | Keycloak for identity, used only through OpenID Connect |
| 0012 | User isolation enforced by PostgreSQL row-level security |
| 0013 | Erase on deletion, with a locked copy for one year |

## 10. Needed from you

Nothing here blocks building M1.

| Item | Needed by |
|---|---|
| A lawyer's answer on rule 8(3): what to keep after deletion, whether health data is included, and what applies before May 2027 | Before M3 stores health data |
| Review of the notice in the appendix by the lawyer | Before the pilot |
| Legal name of the business and a privacy contact email | Before the pilot |
| A domain name, and an email delivery service | Before the pilot |
| GitHub repository (still open from M0) | As soon as possible, so the checks run |

## 11. Risks

| Risk | Response |
|---|---|
| Keycloak needs memory on a 16 GB PC | Limit it to 1 GB locally and measure. Stop it when working on other parts |
| Keycloak security updates are missed | M0's scans cover code dependencies, not container images. Add an image scan in step 2 |
| The lawyer's reading of rule 8(3) differs from this design | What is kept is a setting for each data type |
| Background jobs bypass the signed-in user | Each job runs as the one user it belongs to, under the same database rules |
| Adults-only relies on the user's word | Accepted for the MVP. Recheck with the lawyer and the store rules before launch |
| Deleted data remains in backups | No backups exist yet. The backup design must set an expiry and repeat deletions after a restore |

## 12. Progress

As of 1 January 2027. All 18 criteria pass on the development PC. The GitHub checks have not run on this branch yet.

| # | Proved by |
|---|---|
| 1, 2, 3, 8 | `UserIsolationIntegrationTest` |
| 4, 5, 6 | `SignInIntegrationTest` |
| 7 | `ConsentIntegrationTest` |
| 9, 10, 11, 12, 14 | `ExportAndDeletionIntegrationTest` |
| 13 | `ExportAndDeletionIntegrationTest`, and on the running stack with the real Keycloak |
| 15 | `services/ai/tests/test_app.py`, and on the running stack |
| 16 | `ExportAndDeletionIntegrationTest`, and on the running stack |
| 17 | `infra/smoke/smoke.py` |
| 18 | The M0 tests, updated because unknown addresses now need a token too. The app did not change, so its emulator checks were not repeated |

What differs from the approved design:

- Keycloak 26.8 asks for the email address first and for a password only after it is verified. This is safer: nobody can set a password for someone else's address.
- Finished jobs are removed, so core may delete rows from `jobs`.
- After withdrawing consent, the purpose can be granted again only once its old data is erased. Otherwise the erasure could take new data with it. This takes seconds normally.
- Each type of data has one of three retention rules: `copy`, `expire` or `erase`. Core does not start if a type has none.

Good to know:

- Keycloak's admin API accepts only tokens with the built-in scope `kc-admin-api` since 26.8.2. The realm file assigns it to `lifepilot-core`.
- After a database restart, Keycloak's first few requests can fail until it replaces its old connections.
- Keycloak used about 550 MB during the full-stack test.
- The new image scan reports findings but does not fail the build, because most are in system packages without a fix. The security review in M9 must decide which findings block a release.

## Appendix: draft account notice

For review. Square brackets mark missing details.

> **Your LifePilot AI account**
>
> To create and protect your account, [business name] uses:
>
> - your email address, to sign you in and contact you about your account
> - your password, stored only in a scrambled form that cannot be read back
> - sign-in times, IP address and device type, to protect your account
> - a record of your privacy choices and account activity
> - your confirmation that you are 18 or over
>
> We don't sell this data or use it for advertising. These companies process it for us: [hosting provider], [email provider].
>
> You can see, download or correct your data, or delete your account, at any time in the app. After deletion, we keep a locked copy of your email address, privacy choices, and account and sign-in activity for one year [reason, to be confirmed by the lawyer]. Then we erase it.
>
> Questions or complaints: [name], [email]. We reply within 90 days. If you are not satisfied, you can complain to the Data Protection Board of India.
>
> We ask separately before using any health, fitness or AI features.
