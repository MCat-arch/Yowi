# About Yowi (v1.0.0)

## Product Overview

**Yowi** is an intelligent notification and obligation center built for Android users who manage bills, appointments, subscriptions, travel bookings, and deadlines across busy email inboxes. Rather than acting as a passive inbox mirror or an unverified task generator, Yowi transforms relevant Gmail messages into structured **Action Items** backed by verbatim email evidence, deterministic verification rules, and non-destructive reminders.

---

## Core Design Principles

### 1. AI Generates Candidates; Rules Own State
- Email bodies are treated as **untrusted input** (prompt-injection resistant structured schema extraction via `FirebaseAiService`).
- Extracted values pass through `AiExtractionValidator` to normalize decimal amounts (`1250.50`), 3-letter ISO currency codes (`USD`), ISO dates (`YYYY-MM-DD`), 24-hour times (`HH:mm`), and discard placeholder strings like `"unknown"` or `"N/A"` to `null`.
- Unknown fields are never fabricated.

### 2. Deduplication & Field Protection (`ActionMatcher`)
- Incoming candidates match against existing Action Items via source thread/message links, `referenceCode`, or matching `organization` + `category` + `billingPeriod` / date.
- Similarity in title alone **never** merges distinct obligations (for example, a November electric bill and a December electric bill remain separate items).
- Fields previously edited by the user (`userEditedFields`) are protected from silent AI overwrites; conflicting updates are logged as `conflicting_evidence` in `verificationRecords` and `actionHistory`.

### 3. Evidence-Gated Verification (`VerificationEngine`)
- High model confidence alone never marks an obligation complete.
- Auto-completion requires category-specific settlement evidence (e.g., `payment_confirmation` with matching amount/reference for payments, `booking_confirmation`, or `submission_confirmation`).
- Emails showing `payment_pending` or `payment_initiated` record a `partially_verified` audit entry and keep the Action Item `OPEN`.

### 4. Reliable Reminders & Non-Destructive Snooze (`ReminderSchedulerPolicy` & `ReminderWorker`)
- Default reminders schedule intelligently before deadlines while respecting the user's configured **Quiet Hours**.
- **Snoozing** updates `reminders.scheduledEpochMs` and sets `status = snoozed` without altering the Action Item's true `deadlineDate` or `deadlineEpochMs`.
- **Dismissing** a notification triggers `NotificationDismissReceiver`, which updates only the `notificationDeliveries` record (`dismissed`) and never closes the Action Item.
- Before firing, `ReminderWorker` re-checks live Firestore state and skips alerts for completed or cancelled items.

### 5. Controlled AI Assistant
- The in-app Assistant answers questions strictly grounded in the user's synced `actionItems`, `actionSources`, `reminders`, and `actionHistory`.
- Any suggested state change (completing, cancelling, snoozing, rescheduling, or drafting a follow-up email) is rendered as an explicit proposal card requiring user confirmation before execution.

---

## Privacy, Auth & Cloud Deployment

- **Identity vs. Gmail Scope Separation:** Users authenticate with Google Sign-In (`CredentialManager`) to establish their Firebase UID (`users/{userId}`). Gmail access (`gmail.readonly`) is requested separately only when the user taps **Connect Gmail** or initiates a scan.
- **Zero-Trust Firestore Rules:** All 13 user subcollections (`gmailAccounts`, `scanJobs`, `emailMessages`, `actionItems`, `actionSources`, `evidence`, `verificationRecords`, `actionHistory`, `reminders`, `notificationDeliveries`, `conversations`, `messages`) enforce strict owner-only access (`request.auth != null && request.auth.uid == userId`), immutable audit logs, and optimistic concurrency (`version == existing().version + 1`).
- **Cloud Run Showcase:** Yowi is designed to be demonstrated live via Google AI Studio's **Publish** workflow on Google Cloud Run without requiring Google Play Store registration.
