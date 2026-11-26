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

test("Unauthenticated user cannot read or write any user-scoped collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const past = new Date(Date.now() - 2000);

  await assertFails(unauthDb.collection(`users/${ALICE_UID}/tasks`).get());
  await assertFails(unauthDb.collection(`users/${ALICE_UID}/routines`).get());
  await assertFails(unauthDb.collection(`users/${ALICE_UID}/messages`).get());

  await assertFails(
    unauthDb.collection(`users/${ALICE_UID}/tasks`).doc("task_1").set({
      userId: ALICE_UID,
      title: "Unauthorized task",
      details: "",
      kind: "TASK",
      priority: "NORMAL",
      completed: false,
      createdAt: past,
      updatedAt: past,
    })
  );
});

test("Authenticated owner: valid Kotlin task create, partial update, and cross-user denial", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection(`users/${ALICE_UID}/tasks`).doc("task_1").set({
      userId: ALICE_UID,
      title: "Prepare Q4 briefing",
      details: "Include metrics",
      kind: "TASK",
      priority: "HIGH",
      completed: false,
      dueLabel: "Today 5 PM",
      createdAt: past,
      updatedAt: past,
    })
  );

  // List matches repository query on empty and populated subcollection
  await assertSucceeds(
    aliceDb.collection(`users/${ALICE_UID}/tasks`).orderBy("createdAt", "desc").get()
  );

  // Toggle completed partial update
  await assertSucceeds(
    aliceDb.collection(`users/${ALICE_UID}/tasks`).doc("task_1").update({
      completed: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject ghost @DocumentId `id` field
  await assertFails(
    aliceDb.collection(`users/${ALICE_UID}/tasks`).doc("task_2").set({
      id: "task_2",
      userId: ALICE_UID,
      title: "Bad task",
      details: "",
      kind: "TASK",
      priority: "NORMAL",
      completed: false,
      createdAt: past,
      updatedAt: past,
    })
  );

  // Reject immutable createdAt mutation
  await assertFails(
    aliceDb.collection(`users/${ALICE_UID}/tasks`).doc("task_1").update({
      createdAt: new Date(Date.now() - 100),
      updatedAt: new Date(Date.now() - 100),
    })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb.collection(`users/${ALICE_UID}/tasks`).doc("task_3").set({
      userId: ALICE_UID,
      title: "Future task",
      details: "",
      kind: "TASK",
      priority: "NORMAL",
      completed: false,
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Cross-user read/write/delete denied
  await assertFails(bobDb.collection(`users/${ALICE_UID}/tasks`).get());
  await assertFails(bobDb.collection(`users/${ALICE_UID}/tasks`).doc("task_1").get());
  await assertFails(
    bobDb.collection(`users/${ALICE_UID}/tasks`).doc("task_1").update({
      completed: false,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(bobDb.collection(`users/${ALICE_UID}/tasks`).doc("task_1").delete());
});

test("Authenticated owner: valid routine create, runCount update, and bounds check", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const past = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection(`users/${ALICE_UID}/routines`).doc("routine_morning").set({
      userId: ALICE_UID,
      title: "Morning Briefing",
      triggerPhrase: "Start morning mode",
      summary: "Sets focus timer and opens calendar",
      stepPrompts: ["Set 25 minute focus timer", "Open today calendar"],
      runCount: 0,
      active: true,
      createdAt: past,
      updatedAt: past,
    })
  );

  await assertSucceeds(
    aliceDb.collection(`users/${ALICE_UID}/routines`).doc("routine_morning").update({
      runCount: 1,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject negative runCount or >10 steps
  await assertFails(
    aliceDb.collection(`users/${ALICE_UID}/routines`).doc("routine_bad").set({
      userId: ALICE_UID,
      title: "Overflow",
      triggerPhrase: "Too many",
      summary: "",
      stepPrompts: Array(11).fill("step"),
      runCount: 0,
      active: true,
      createdAt: past,
      updatedAt: past,
    })
  );
});

test("Authenticated owner: valid message create and list query", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection(`users/${ALICE_UID}/messages`).doc("msg_1").set({
      userId: ALICE_UID,
      role: "MAYRA",
      text: "Aapka 7 AM alarm aur focus task ready hai.",
      intentSummary: "Set morning alarm and task",
      stepSummaries: ["SET_ALARM: 07:00", "CREATE_TASK: Review notes"],
      createdAt: past,
      updatedAt: past,
    })
  );

  await assertSucceeds(
    aliceDb.collection(`users/${ALICE_UID}/messages`).orderBy("createdAt", "asc").get()
  );

  await assertFails(bobDb.collection(`users/${ALICE_UID}/messages`).get());
});
