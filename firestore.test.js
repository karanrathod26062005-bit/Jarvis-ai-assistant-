const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const KARAN_UID = "karan_uid_1";
const OTHER_UID = "other_uid_2";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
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

test("Unauthenticated user cannot read or write any collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const past = new Date(Date.now() - 2000);
  await assertFails(unauthDb.collection("users").doc(KARAN_UID).get());
  await assertFails(unauthDb.collection("users").doc(KARAN_UID).collection("tasks").get());
  await assertFails(
    unauthDb.collection("users").doc(KARAN_UID).collection("tasks").doc("t1").set({
      userId: KARAN_UID,
      title: "Buy milk",
      priority: "HIGH",
      category: "SHOPPING",
      completed: false,
      createdAt: past,
      updatedAt: past,
    })
  );
});

test("Owner can manage profile, tasks, memories, messages, and contacts with Kotlin-aligned payloads", async () => {
  const db = testEnv.authenticatedContext(KARAN_UID).firestore();
  const created = new Date(Date.now() - 5000);
  const updated = new Date(Date.now() - 1000);

  // UserProfile create & partial update
  await assertSucceeds(
    db.collection("users").doc(KARAN_UID).set({
      userId: KARAN_UID,
      preferredName: "Karan Sir",
      languageMode: "HINGLISH",
      autoSpeak: true,
      voiceEnabled: true,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    db.collection("users").doc(KARAN_UID).update({
      languageMode: "HINDI",
      updatedAt: updated,
    })
  );

  // Tasks create, list, partial update, delete
  await assertSucceeds(
    db.collection("users").doc(KARAN_UID).collection("tasks").doc("task_1").set({
      userId: KARAN_UID,
      title: "Doodh aur bread lena hai",
      priority: "HIGH",
      category: "SHOPPING",
      dueLabel: "Aaj shaam",
      completed: false,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(db.collection("users").doc(KARAN_UID).collection("tasks").get());
  await assertSucceeds(
    db.collection("users").doc(KARAN_UID).collection("tasks").doc("task_1").update({
      completed: true,
      updatedAt: updated,
    })
  );

  // Reject ghost field / @DocumentId id key / future timestamp
  await assertFails(
    db.collection("users").doc(KARAN_UID).collection("tasks").doc("task_bad_id").set({
      id: "task_bad_id",
      userId: KARAN_UID,
      title: "Invalid",
      priority: "LOW",
      category: "PERSONAL",
      completed: false,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertFails(
    db.collection("users").doc(KARAN_UID).collection("tasks").doc("task_bad_time").set({
      userId: KARAN_UID,
      title: "Future",
      priority: "LOW",
      category: "PERSONAL",
      completed: false,
      createdAt: new Date(Date.now() + 60000),
      updatedAt: created,
    })
  );
  await assertFails(
    db.collection("users").doc(KARAN_UID).collection("tasks").doc("task_1").update({
      createdAt: updated,
      updatedAt: updated,
    })
  );

  // Memory create & update
  await assertSucceeds(
    db.collection("users").doc(KARAN_UID).collection("memories").doc("mem_1").set({
      userId: KARAN_UID,
      content: "Karan Sir prefers black coffee in the morning",
      category: "HABIT",
      source: "VOICE",
      pinned: true,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    db.collection("users").doc(KARAN_UID).collection("memories").doc("mem_1").update({
      pinned: false,
      updatedAt: updated,
    })
  );
  await assertSucceeds(db.collection("users").doc(KARAN_UID).collection("memories").get());

  // Messages create (immutable - update denied)
  await assertSucceeds(
    db.collection("users").doc(KARAN_UID).collection("messages").doc("msg_1").set({
      userId: KARAN_UID,
      role: "ASSISTANT",
      text: "Ji Karan Sir, maine yaad rakh liya hai.",
      actionType: "YOUTUBE",
      actionTarget: "lofi hindi songs",
      actionTitle: "YouTube: lofi hindi songs",
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertFails(
    db.collection("users").doc(KARAN_UID).collection("messages").doc("msg_1").update({
      text: "Tampered",
    })
  );

  // Contacts create & update
  await assertSucceeds(
    db.collection("users").doc(KARAN_UID).collection("contacts").doc("c_1").set({
      userId: KARAN_UID,
      name: "Rahul",
      relation: "Friend",
      phone: "+919876543210",
      email: "rahul@example.com",
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(db.collection("users").doc(KARAN_UID).collection("contacts").get());
});

test("Cross-user isolation blocks other users from reading or writing Karan Sir's data", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const past = new Date(Date.now() - 5000);
    await context.firestore().collection("users").doc(KARAN_UID).collection("memories").doc("secret_1").set({
      userId: KARAN_UID,
      content: "Private memory",
      category: "FACT",
      source: "MANUAL",
      pinned: true,
      createdAt: past,
      updatedAt: past,
    });
  });

  const otherDb = testEnv.authenticatedContext(OTHER_UID).firestore();
  await assertFails(otherDb.collection("users").doc(KARAN_UID).get());
  await assertFails(otherDb.collection("users").doc(KARAN_UID).collection("memories").get());
  await assertFails(otherDb.collection("users").doc(KARAN_UID).collection("memories").doc("secret_1").get());
  await assertFails(otherDb.collection("users").doc(KARAN_UID).collection("memories").doc("secret_1").delete());
});
