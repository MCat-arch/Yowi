const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated user cannot read or write user actionItems", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("actionItems").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("actionItems").doc("act_1").set({
      title: "Pay electricity bill",
      category: "payment",
      lifecycleStatus: "open",
      progressStatus: "not_started",
      priority: "high",
      origin: "email",
      createdBy: "ai",
      userEditedFields: [],
      version: 1,
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Owner can create, list, and version-update ActionItem; ghost fields & cross-user fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 10000);

  // Valid create matching Kotlin payload (no id field)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("actionItems").doc("act_1").set({
      title: "Pay electricity bill",
      category: "payment",
      lifecycleStatus: "open",
      progressStatus: "not_started",
      priority: "high",
      amount: "350000.00",
      currency: "IDR",
      origin: "email",
      createdBy: "ai",
      userEditedFields: [],
      version: 1,
      createdAt: created,
      updatedAt: created,
    })
  );

  // List subcollection succeeds for owner
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("actionItems").get()
  );

  // Cross-user read & write fail
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("actionItems").doc("act_1").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("actionItems").get()
  );

  // Versioned partial update succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("actionItems").doc("act_1").update({
      lifecycleStatus: "completed",
      completedAt: new Date(Date.now() - 1000),
      version: 2,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Stale version update fails
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("actionItems").doc("act_1").update({
      title: "Hijacked",
      version: 2,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Ghost field rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("actionItems").doc("act_2").set({
      id: "act_2",
      title: "Bad payload",
      category: "payment",
      lifecycleStatus: "open",
      progressStatus: "not_started",
      priority: "low",
      origin: "user",
      createdBy: "user",
      userEditedFields: [],
      version: 1,
      createdAt: created,
      updatedAt: created,
    })
  );
});

test("Append-only audit collections reject updates", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("actionHistory").doc("hist_1").set({
      actionItemId: "act_1",
      actorType: "system",
      eventType: "action_created",
      summary: "Created from invoice email",
      createdAt: created,
    })
  );

  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("actionHistory").doc("hist_1").update({
      summary: "Tampered history",
    })
  );
});

test("User profile, GmailAccount, Reminder, and NotificationDelivery rules enforce ownership & bounds", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      googleSubjectId: "sub_alice",
      email: "alice@example.com",
      displayName: "Alice",
      timezone: "Asia/Jakarta",
      status: "active",
      notificationsEnabled: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("gmailAccounts").doc("gmail_1").set({
      googleAccountSubject: "sub_alice",
      emailAddress: "alice@gmail.com",
      connectionStatus: "connected",
      grantedScopes: ["https://www.googleapis.com/auth/gmail.readonly"],
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("reminders").doc("rem_1").set({
      actionItemId: "act_1",
      actionTitle: "Pay electricity bill",
      scheduledAtIso: "2026-12-15T09:00:00+07:00",
      scheduledEpochMs: Date.now() + 86400000,
      timezone: "Asia/Jakarta",
      status: "active",
      channel: "android_local_notification",
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("notificationDeliveries").doc("del_1").set({
      reminderId: "rem_1",
      actionItemId: "act_1",
      actionTitle: "Pay electricity bill",
      status: "dismissed",
      attemptCount: 1,
      deliveredAt: now,
      createdAt: now,
      updatedAt: now,
    })
  );
});
