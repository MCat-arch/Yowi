# Yowi (v1.0.0)

**AI-Powered Intelligent Notification & Action Center for Android**

Yowi turns noisy email inboxes (Gmail OAuth + IMAP App Password) and easy-to-dismiss alerts into structured, evidence-backed **Action Items** and deterministic reminders — built with Kotlin, Jetpack Compose (Material 3), Firebase AI Logic (Gemini), Cloud Firestore, Jakarta Mail (IMAPS), and the Gmail API.

> **Live Hosting Note:** Yowi can be demonstrated and shared directly via **Google Cloud Run** through Google AI Studio's **Publish** flow (using your Cloud Run / Google Cloud credits — **no Google Play Console registration or fee required**).

---

## Screenshots & UI Previews

| Onboarding & Google Sign-In | Home Dashboard |
| :---: | :---: |
| ![Onboarding UI Preview](docs/screenshots/01_onboarding.jpg) | ![Home Dashboard UI Preview](docs/screenshots/02_home_dashboard.jpg) |
| **Action Detail, Evidence & Audit** | **Yowi AI Assistant** |
| ![Action Detail UI Preview](docs/screenshots/03_action_detail.jpg) | ![Yowi AI Assistant UI Preview](docs/screenshots/04_ai_assistant.jpg) |

*(Visual UI previews representing Yowi v1.0.0's Cozy Mint-Teal Material 3 interface across Onboarding, Home Dashboard, Action Detail, and AI Assistant.)*

---

## Why Yowi? (Problem Statement)

Important obligations — utility bills, tax filings, clinic appointments, subscription renewals, and booking confirmations — arrive buried inside promotional emails and standard push notifications. Swiping away a notification or marking an email as read does not mean the obligation is settled, yet traditional notification centers and simple to-do lists treat alerts as disposable.

Yowi solves this by enforcing three core guarantees:

1. **Dismissal Is Never Completion:** Swiping away a notification updates only `notificationDeliveries` (`dismissed`), never `lifecycleStatus` on the underlying Action Item.
2. **AI Proposes, Deterministic Rules Decide:** Gemini extracts structured candidates and verbatim evidence quotes, while deterministic Kotlin policies (`ActionMatcher` & `VerificationEngine`) own deduplication, field protection (`userEditedFields`), and automatic completion. Pending or initiated payments never auto-complete an obligation.
3. **Separated Identity & Read-Only Gmail Access:** Users sign in with Google via Jetpack Credential Manager first, then separately authorize `gmail.readonly` only when they choose to scan a selected date range.

---

## Core Features

- **10-Screen Cozy Companion UI (Material 3):**
  1. **Onboarding & Google Sign-In** — Credential Manager Google Sign-In + Firebase Auth.
  2. **Home Dashboard** — Companion room header, verified clarity progress bar, overdue alerts, quick manual action creation (`+`), and prioritized open actions.
  3. **Action List** — Search and filter by lifecycle (`Open`, `Completed`, `Cancelled`), category, and urgency.
  4. **Action Detail** — Linked source emails (`ActionSource`), verbatim extracted quotes (`EvidenceRecord`), policy verdicts (`VerificationRecord`), edit controls, and full `ActionHistory` audit trail.
  5. **Yowi AI Assistant** — Grounded Q&A over live Action Items, evidence, reminders, and history, with confirmation-gated action proposals (`Complete`, `Cancel`, `Snooze 2h`, `Reschedule +1d`, `Draft Follow-Up`).
  6. **Connected Email Accounts** — Add multiple email accounts using read-only Gmail OAuth (`gmail.readonly`) or encrypted local **IMAP TLS App Passwords** (works with any Gmail, Outlook, Yahoo, or custom email without OAuth verification), with per-account Pause/Reconnect/Remove controls.
  7. **Sequential Multi-Account Scan Period** — Timezone-aware date range picker, preset windows (`7d`, `14d`, `30d`), sequential one-by-one queue across all connected accounts, and cancellable progress tracker.
  8. **Reminders** — Deterministic `WorkManager` notifications tagged with the source mailbox email, respecting user Quiet Hours and non-destructive Snooze (`+15m`, `+1h`, `+1d`) that preserves original deadlines.
  9. **Notifications & Audit History** — Tabbed log of `Deliveries`, `Audit`, and processed/ignored `Emails` across all connected mailboxes.
  10. **Settings & Account** — Quiet Hours configuration, `POST_NOTIFICATIONS` permission management, Sign Out, and full account data deletion.

---

## Architecture & Tech Stack

| Layer | Technology |
| :--- | :--- |
| **UI & Navigation** | Kotlin, Jetpack Compose, Material 3, Navigation Compose, custom `Nunito` & `Plus Jakarta Sans` typography |
| **Authentication** | Firebase Auth + Jetpack Credential Manager (`GetSignInWithGoogleOption` / `GetGoogleIdOption`) |
| **Email Integrations** | Gmail OAuth (`Identity.getAuthorizationClient` + Retrofit) & Encrypted Local IMAP (`AndroidKeyStore` AES-GCM + Eclipse Angus Jakarta Mail IMAPS) |
| **Cloud AI** | Firebase AI Logic (`Firebase.ai`) with `gemini-4-hydrogen` primary, `gemini-3.5-flash-lite` fallback, structured JSON `Schema`, and Firebase App Check (reCAPTCHA Enterprise in release builds) |
| **Cloud Database** | Cloud Firestore with strict per-user zero-trust security rules (`firestore.rules`) and `userEditedFields` conflict protection |
| **Background Reminders** | `WorkManager` (`ReminderWorker` + `NotificationDismissReceiver`) |

### Project Structure

```text
.
├── app/
│   ├── build.gradle.kts                 # App module config (Yowi v1.0.0)
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml      # Least-privilege permissions & receivers
│       │   ├── java/com/example/
│       │   │   ├── MainActivity.kt      # Edge-to-edge host & Navigation graph
│       │   │   ├── app/                 # Firebase App Check initialization
│       │   │   ├── data/
│       │   │   │   ├── ai/              # FirebaseAiService (structured extraction & assistant)
│       │   │   │   ├── auth/            # Google Sign-In & Gmail OAuth helpers
│       │   │   │   ├── firestore/       # YowiDataRepository & YowiFirestoreRepository
│       │   │   │   ├── gmail/           # Gmail Retrofit API & MimeNormalizer
│       │   │   │   ├── model/           # Domain & Firestore models
│       │   │   │   └── worker/          # WorkManager reminders & dismiss receiver
│       │   │   ├── domain/policy/       # ActionMatcher, VerificationEngine, Validator, ReminderPolicy
│       │   │   └── ui/
│       │   │       ├── components/      # AsyncDrawableImage, ActionCard, BottomNavBar
│       │   │       ├── screens/         # All 10 Compose screens
│       │   │       ├── theme/           # Cozy Mint-Teal ColorScheme, Typography, Shapes
│       │   │       └── viewmodel/       # YowiViewModel state & orchestration
│       │   └── res/                     # Adaptive launcher icons, nodpi artwork, fonts, strings
│       └── test/java/com/example/       # Unit & Robolectric policy tests
├── .github/workflows/
│   └── build-apk.yml                    # GitHub Actions CI to test, build & upload Yowi-v1.0.0.apk
├── docs/
│   ├── ABOUT_YOWI.md                    # Deep-dive product & technical specification summary
│   └── screenshots/                     # App UI preview images
├── firestore.rules                      # Owner-scoped Firestore security rules
├── firebase-blueprint.json              # Firestore schema blueprint
├── metadata.json                        # AI Studio platform metadata
└── README.md
```

---

## Download & Install on Your Android Device (GitHub Artifact)

Once this repository is pushed to GitHub (via AI Studio **Push to GitHub**):

1. Open your GitHub repository and go to the **Actions** tab → **Build Yowi APK** (runs automatically on every push or manually via **Run workflow**).
2. *(Required for Google Sign-In & Gmail OAuth in CI APKs)* In **Settings → Secrets and variables → Actions**, ensure these two repository secrets are set:
   - `GOOGLE_SERVICES_JSON`: full JSON contents of `app/google-services.json`.
   - `DEBUG_KEYSTORE_BASE64`: base64 contents of `debug.keystore.base64` (so the CI APK is signed with the exact SHA-1 fingerprint registered in Firebase; the workflow verifies this SHA-1 match automatically).
3. Download the **`Yowi-v1.0.0-apk`** artifact (**Release APK** `Yowi-v1.0.0.apk`, using Firebase App Check **reCAPTCHA Enterprise** and signed with the project's verified Firebase/Google OAuth SHA-1 keystore so Google Sign-In, Firestore, Gemini AI Assistant, and Gmail/IMAP scanning work on physical phones).
4. *(Optional)* Pushing a version tag such as `git tag v1.0.0 && git push origin v1.0.0` also creates a **GitHub Release** with `Yowi-v1.0.0.apk` attached directly under **Releases**.
5. Transfer or download `Yowi-v1.0.0.apk` onto your Android phone, tap the file, and allow installation from your browser/file manager.

---

## Verification & Local Build

Run the unit and Robolectric policy test suite:

```bash
./gradlew :app:testDebugUnitTest
```

Build the installable Android Release APK locally (using an upload-aliased keystore matching your Firebase SHA-1):

```bash
KEYSTORE_PATH=/path/to/upload.jks STORE_PASSWORD=android KEY_PASSWORD=android ./gradlew :app:assembleRelease
```

The Release APK is output to `app/build/outputs/apk/release/app-release.apk`.

---

## Cloud Run & AI Studio Hosting

Yowi is configured to run in Google AI Studio's streaming Android preview environment and can be published directly to **Google Cloud Run** using AI Studio's **Publish** action (utilizing your Google Cloud / Cloud Run credits without Google Play Console registration).

For a detailed breakdown of Yowi's product design, AI pipeline boundaries, and data integrity guarantees, see [`docs/ABOUT_YOWI.md`](docs/ABOUT_YOWI.md).
