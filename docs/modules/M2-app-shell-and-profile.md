# M2: App shell, sign-up, profile and mode switching

| | |
|---|---|
| **SCALE phase** | Create |
| **Status** | Approved 1 January 2027. Built; the iPhone compile (criterion 19) is still open |
| **Date** | 1 January 2027 |
| **Depends on** | M0, M1 |
| **Needed by** | Every later module with a screen |

## 1. Purpose

Give users a real app: create an account, sign in, set up a short profile, switch between Normal User and Player, and control their data. Later modules add their screens to this shell.

M2 is done when a new user can do all of this on an Android device against the real stack, without help.

## 2. Decisions for you

Approving this spec approves the recommended option for each.

| # | Decision | Recommended | Main alternative |
|---|---|---|---|
| 1 | Sign-in pages | **Keycloak's own pages, in the phone's browser, styled as LifePilot** (section 4.2) | Password fields inside the app. Looks smoother, but the app would handle passwords, which ADR 0011 avoids |
| 2 | What the profile asks for | **Name, mode, sports and level. All optional** (section 4.4) | Also height, weight, age and injuries now. That is health data, and needs the lawyer's answer first |
| 3 | Body Condition Profile | **Starts in M3**, with its own consent, and grows when a feature needs more | Build all of it in M2 |
| 4 | Sports | **A list of common sports, plus "Other" where the user types the name** | Free text only. Simpler, but later modules could not recognise a sport reliably |
| 5 | iPhone | **Finish M2 on Android. GitHub compiles the iPhone app, but nobody tries it until you have a Mac and an iPhone** | Wait for a Mac before finishing M2 |

Decision 3 fills a gap: the HLD puts the Body Condition Profile in the first release, but our module list did not say where.

## 3. Scope

**In scope**

- Welcome, privacy notice, sign-up, sign-in, sign-out
- Password reset and change, and email change, through Keycloak's pages
- Profile set-up, profile editing and mode switching
- Privacy screens: consents, activity, data download and account deletion
- Home screen for each mode
- Backend: profile, list of sports, and a new consent purpose `profile`
- LifePilot styling for the app, Keycloak's pages and its emails
- Clear messages when something is offline, expired or not available

**Out of scope**

| Item | Arrives in |
|---|---|
| Height, weight, age, goals, injuries and other health data | M3 and the modules that first need each |
| Logging and the real dashboard | M3 |
| AI chat | M5 |
| Notifications | M8 |
| Translations. All texts are kept in one place so they can be translated | Before launch |
| Working without a connection | Not planned for the MVP |
| Google and Apple sign-in, passkeys, unlocking with a fingerprint | After M2, if you want them |
| Usage analytics and crash reports | Decide before the pilot, because they send data to other companies |

## 4. Design

### 4.1 Screens

```text
Welcome ──Create account──> Privacy notice + "I am 18 or over" ──> Keycloak: email, verify, password
   │                                                                          │
   └──Sign in──> Keycloak ────────────────────────────────────────────────────┤
                                                                              v
                                            Profile set-up (can be skipped) ──> Home
                                                                              │
                                     Home | You ── Profile, mode, privacy, sign-in details, sign out
```

| Screen | What the user can do |
|---|---|
| Welcome | Create an account or sign in |
| Privacy notice | Read the notice, confirm 18 or over, agree |
| Profile set-up | Read what the profile is used for, then agree and fill it in, or skip |
| Home | See a greeting, the current mode and what is set up. It says plainly that logging comes later, and shows no sample numbers |
| You | Edit the profile, switch mode, and open the screens below |
| Privacy and data | See and change consents, view activity, download data, delete the account |
| Sign-in details | Change email or password, sign out |
| System status | The M0 screen. Shown in development builds only |

The app has two tabs, Home and You. Later modules add a tab only when it has something to show.

**The notice comes before sign-up.** Keycloak collects the email address, so the user must see the notice first. After sign-up, the app registers the user with the notice version they agreed to. If someone signs in without having registered, or the account notice needs a new decision, the app shows the notice again.

### 4.2 Sign-in

- Standard authorization code flow with PKCE, in the phone's browser. The app never sees the password.
- Tapping **Sign in** always asks for the password (`prompt=login`), so a browser session left on a shared phone cannot sign someone in.
- The access token stays in memory. The refresh token is encrypted on the device and left out of Android backups.
- The app renews its session quietly. Only one renewal runs at a time, because Keycloak accepts each refresh token once.
- If a session cannot be renewed, the app asks the user to sign in and then returns to the same screen. If only the network failed, the user stays signed in.
- Download and deletion need a sign-in from the last 10 minutes. The app explains this and opens the sign-in page only if the core asks for it.
- Signing out cancels the refresh token at Keycloak and removes everything stored on the device. Without a connection, the device is still cleared, and the app says that the session ends on the server after 30 days without use.
- Release builds refuse addresses that are not HTTPS.

I tested the two assumptions behind this on our Keycloak 26.8.4: `prompt=login` always asks for the password and counts as a new sign-in, while renewing a session does not.

The link back to the app uses a custom address (`com.lifepilot.app:/oauth2redirect`). Another app could claim the same address, but PKCE stops it from using what it receives. Once we have a domain, we should switch to verified HTTPS links.

### 4.3 Modes

- Mode is a setting on one account, not a type of account. It changes what the app shows, never what the user is allowed to access.
- Everyone starts as a Normal User.
- Player needs at least one sport. The app asks for it while switching.
- Switching back keeps the sports, so nothing has to be entered again.
- No screen or rule depends on a particular sport.

### 4.4 Profile

| Field | Rules |
|---|---|
| Name | Optional, up to 50 characters. What the app calls the user |
| Mode | Normal User or Player |
| Sports | Up to 5, the first is the main one. From the list, or "Other" with a name of up to 40 characters |
| Level, for each sport | Recreational, amateur or professional, as in the HLD |

- The profile has its own consent purpose, `profile`, separate from the account. Skipping it leaves a working Normal User app. Choosing Player asks for it, because that stores sports.
- Withdrawing the consent erases the profile, using M1's existing process, and the app returns to Normal User.
- Names typed by users are plain text, never instructions. This matters once the AI reads the profile in M5.
- Missing fields are shown as "Not set", never as a default value.

### 4.5 Download and deletion

- **Download:** the app opens the phone's own "Save as" screen, where the user chooses the place. The app keeps no copy. (Changed while building: the share screen that was planned offers no place to save on some Android phones.)
- **Delete account:** the app shows what is erased, what is kept and for how long. The user then confirms, signs in again if needed, and the app clears the device.
- M1 returns these details only after the deletion has been requested, but the user must see them before. So M2 adds a call that returns them without deleting anything.

### 4.6 How the app is built

| Need | Choice | Version checked | Why |
|---|---|---|---|
| Sign-in | `flutter_appauth` | 13.3.0 | Uses the phone's browser and supports PKCE, `prompt` and extra parameters |
| Stored token | `flutter_secure_storage` | 11.2.0 | iOS Keychain; encrypted storage on Android |
| Navigation | `go_router` | 18.2.1 | Made by the Flutter team; handles redirects when signed out |
| State | `flutter_riverpod` | 3.5.0 | Shared state for session and profile, easy to replace in tests |
| Saving the download | `file_picker` | 13.6.3 | Opens the phone's "Save as" screen |
| Texts | Flutter's own localization | With Flutter | One file for each language |

Versions are from pub.dev on 1 January 2027. I have not yet built the app with them together; that is the first step.

Each feature has its own folder with its screens, state and API calls. One shared client adds the token and trace ID, and turns problem responses into typed errors.

### 4.7 Look and accessibility

- Colours come from the logo, with light and dark themes.
- Text can grow to 200% without being cut off. Contrast and button sizes follow the platform guidelines. Every control has a name for screen readers.
- Keycloak's pages and emails get the same colours, logo and wording.

## 5. API contract

Changed first in `contracts/openapi/core.yaml`. All calls need an access token.

| Endpoint | Purpose | Notes |
|---|---|---|
| `GET /api/v1/sports` | List of sports | Code and name |
| `GET /api/v1/me/profile` | Read the profile | `403 consent-required` without the `profile` consent |
| `PUT /api/v1/me/profile` | Save the whole profile | If two devices save, the last one counts |
| `GET /api/v1/me/deletion` | What deletion would erase and keep | Changes nothing |

```json
{
  "name": "Asha",
  "mode": "player",
  "sports": [
    { "code": "badminton", "otherName": null, "level": "amateur" },
    { "code": "other", "otherName": "Mallakhamb", "level": "recreational" }
  ]
}
```

New error: `400 sport-required`, when Player is saved without a sport. Other invalid values get the usual `400`.

Everything else uses the M1 API as it is.

## 6. Data model

| Table | Holds | Running core may |
|---|---|---|
| `sports` | Code, name, order | Read |
| `profiles` | User, name, mode, time of last change | Read, add, change, delete |
| `profile_sports` | User, position, sport, other name, level | Read, add, change, delete |

`profiles` and `profile_sports` have row-level security and are part of export and erasure. Their retention rule is `copy`, like the other M1 data, until the lawyer answers on rule 8(3).

A new core module, `profile`, owns these tables. It uses `ConsentGuard` for every read and write. Saving a profile adds an activity entry without its contents.

## 7. Legal and store requirements

An engineering reading, not legal advice.

| Requirement | Source | Response |
|---|---|---|
| Notice before or with the request for consent | DPDP Act s. 5 | Notice before sign-up, and before the profile |
| Withdrawing is as easy as consenting | DPDP Act s. 6(4) | One switch for each optional purpose |
| Correct personal data | DPDP Act s. 12 | Profile editing; email change through Keycloak |
| Don't require personal information the app does not need | App Store 5.1.1(v) | The profile can be skipped |
| Delete the account inside the app | App Store 5.1.1(v), Google Play | Section 4.5 |
| Link to the privacy policy inside the app | App Store 5.1.1(i), Google Play | Place for the link in the privacy screen. The policy itself is needed before store submission |

Sources: [App Store guidelines](https://developer.apple.com/app-store/review/guidelines/), [Google Play user data policy](https://support.google.com/googleplay/android-developer/answer/10144311), [Google Play account deletion](https://support.google.com/googleplay/android-developer/answer/13327111), [Keycloak account actions](https://www.keycloak.org/docs/latest/server_admin/), [Android backup](https://developer.android.com/identity/data/autobackup), [flutter_appauth](https://pub.dev/packages/flutter_appauth), [flutter_secure_storage](https://pub.dev/packages/flutter_secure_storage). DPDP sources are in the M1 spec.

## 8. Acceptance criteria

**T** is an automated test that also runs on GitHub. **D** is a check on the Android emulator against the real stack, run from this PC.

| # | Criterion | Proof |
|---|---|---|
| 1 | A new user creates an account, verifies the email, sets up a profile and reaches Home | D |
| 2 | The privacy notice is shown before Keycloak asks for an email, and the agreed version is what gets recorded | T, D |
| 3 | After closing and reopening the app, the user is still signed in | T, D |
| 4 | Several calls with an expired access token cause one renewal, and all succeed | T |
| 5 | A session that cannot be renewed leads to sign-in. A network failure does not sign the user out | T |
| 6 | After signing out, no token is left on the device, the old refresh token is refused, and signing in asks for the password | T, D |
| 7 | Tokens, passwords, emails and names never appear in app or core logs | T, D |
| 8 | Skipping the profile leaves a working app, and nothing about the profile is stored | T |
| 9 | Normal User to Player and back works on one account and keeps the sports | T, D |
| 10 | Player cannot be saved without a sport, in the app or through the API | T |
| 11 | One user cannot read or change another's profile, through the API or in SQL | T |
| 12 | Withdrawing the `profile` consent erases the profile and returns the app to Normal User | T |
| 13 | The data download contains the profile, can be saved outside the app, and leaves no copy in the app | T, D |
| 14 | Before confirming deletion, the user sees what is erased, what is kept and for how long. Afterwards the device is clear and signing in fails | T, D |
| 15 | Every screen has a clear message and a way forward when the core or Keycloak is unreachable | T |
| 16 | Screens pass the contrast, button size and naming checks, and work at 200% text size | T |
| 17 | A release build refuses an address without HTTPS | T |
| 18 | Password reset, password change and email change work through Keycloak's pages | D |
| 19 | The iPhone app compiles | GitHub, after merging |
| 20 | All M0 and M1 criteria still pass | T, D |

## 9. Implementation order

Each step is a separate, reviewable change.

1. Decision records, API contract, and a build with the new packages on Android
2. Backend: sports, profile and its consent, deletion preview
3. App: shared client, navigation, theme and texts
4. Notice, sign-up, sign-in, session renewal and sign-out
5. Profile set-up, editing and mode switching
6. Consents, activity, download and deletion
7. Styling for Keycloak's pages and emails; password and email changes
8. Full check on the Android emulator, then the documents

**Decision records to write after approval**

| ADR | Decision |
|---|---|
| 0014 | Sign-in through the phone's browser, and how the app keeps its session |
| 0015 | Mode is a setting; the profile is optional and has its own consent |
| 0016 | Navigation and state packages for the app |

## 10. Needed from you

Nothing here blocks building M2.

| Item | Needed by |
|---|---|
| The logo as a file: SVG, or PNG of at least 1024 × 1024 | Step 3. Without it, I use the name in text |
| Your corrections to the sports list in the appendix | Any time; adding a sport later is easy |
| The lawyer's answer on rule 8(3) | Before M3 |
| A Mac and an iPhone for testing | As soon as possible, and at the latest before M7 |
| Whether the app requires Android 11 or newer (see ADR 0014) | Before the pilot |
| Languages for launch, and a translator | Before launch |
| Business name, privacy contact, privacy policy, domain and email service | Before the pilot |

## 11. Risks

| Risk | Response |
|---|---|
| The iPhone app is compiled but never tried | Stated openly in the results. Plan a day of iPhone testing as soon as a Mac is available |
| The verification email is opened on another device, so the app does not continue by itself | The app explains this and offers **Sign in**. Checked in step 4 |
| The network drops while a session is being renewed, and the one-time refresh token is lost | The user signs in again. Nothing else is lost |
| Email change is off by default in Keycloak, and I have not tried it with our settings | Checked first in step 7. If it does not work, I bring you the options |
| Our Android settings contain a line (`taskAffinity`) that can break the return from the browser, according to the sign-in package | Checked in step 1 |
| A Keycloak update changes the pages we style | Change only colours, logo and texts, not the page structure |
| A typed name or sport contains something offensive or harmful | Only the user sees it in M2. M5 must treat it as untrusted |

## 12. Results

As of 1 January 2027, on the development PC. 19 of 20 criteria pass. Criterion 19 can only be checked on GitHub.

"Phone" means the Android 14 emulator with the real core and Keycloak. "Full stack" means `infra/smoke/smoke.py`.

| # | Proved by |
|---|---|
| 1 | Phone |
| 2, 3, 9, 13, 14 | `app_test.dart`, `ProfileIntegrationTest`, `ExportAndDeletionIntegrationTest`, and the phone |
| 4, 5, 17 | `session_test.dart` |
| 6 | `session_test.dart` and the phone. Keycloak refusing the old token: a separate check against the real Keycloak |
| 7 | `session_test.dart`, full stack, and a search of the phone's and core's logs after the phone checks |
| 8, 12 | `app_test.dart`, `ProfileIntegrationTest` |
| 10 | `app_test.dart`, `ProfileIntegrationTest` |
| 11 | `ProfileIntegrationTest` |
| 15, 16 | `every_screen_test.dart`, `app_test.dart` |
| 18 | Password and email change: phone and full stack. Password reset: full stack only |
| 19 | Open. GitHub compiles the iPhone app only on `main` |
| 20 | All earlier tests, and full stack |

What differs from the approved design:

- The download opens the phone's "Save as" screen, not the share screen. On the test phone, the share screen offered no place to save the file.

Found on the phone and fixed:

- After confirming the email address, the browser could not return to the app (`taskAffinity`, see ADR 0014).
- After a confirmed email change, the app showed the old address for up to five minutes.
- The keyboard covered the sport that the user had just chosen.

Good to know:

- Fixing the return from the browser removed a partial protection against malicious apps on Android 7 to 10. Requiring Android 11 would close this gap. See ADR 0014.
- The emulator has only a simple test browser. Chrome, which most Android phones use, has not been tried.
- The iPhone app has never been run.
- If someone signs up in a browser where another LifePilot user is still signed in, Keycloak refuses with a message. Signing out in the app first avoids it.
- The app still has Flutter's standard icon until the logo file is available.

## Appendix: drafts for review

**Notice for the purpose `profile`**

> **Your LifePilot AI profile**
>
> If you agree, [business name] stores the name you choose, whether you use the app as a Normal User or a Player, and your sports and levels. We use this to adapt the app to you, and for nothing else.
>
> We don't sell it or use it for advertising. [Hosting provider] stores it for us.
>
> This is optional. You can change your profile at any time, or withdraw your agreement under **Privacy and data**. We then erase it from the app and keep a locked copy for one year [reason, to be confirmed by the lawyer].
>
> Questions or complaints: [name], [email].

**First list of sports**

Archery, athletics, badminton, basketball, boxing, chess, cricket, cycling, football, golf, gymnastics, handball, hockey, judo, kabaddi, karate, kho kho, mountaineering, rowing, rugby, shooting, skating, squash, swimming, table tennis, taekwondo, tennis, triathlon, volleyball, weightlifting, wrestling, yoga, and Other.
