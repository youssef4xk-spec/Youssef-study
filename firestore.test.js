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
const ADMIN_UID = "admin_youssef";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validProfile(uid, overrides = {}) {
  const past = new Date(Date.now() - 1000);
  return {
    userId: uid,
    displayName: "Student Name",
    email: "student@example.com",
    provider: "google",
    createdAt: past,
    updatedAt: past,
    ...overrides,
  };
}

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

test("Unauthenticated user cannot read, list, or write profiles", async () => {
  const db = testEnv.unauthenticatedContext().firestore();
  await assertFails(db.collection("users").doc(ALICE_UID).get());
  await assertFails(db.collection("users").get());
  await assertFails(
    db.collection("users").doc(ALICE_UID).set(validProfile(ALICE_UID))
  );
});

test("Owner can create, read, update, and delete own UserProfile", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ref = aliceDb.collection("users").doc(ALICE_UID);
  const created = validProfile(ALICE_UID);

  await assertSucceeds(ref.set(created));
  await assertSucceeds(ref.get());
  await assertSucceeds(
    ref.update({
      displayName: "Alice Updated",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertSucceeds(ref.delete());
});

test("Cross-user PII isolation blocks Bob from reading or writing Alice profile", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set(validProfile(ALICE_UID))
  );
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      displayName: "Hacked",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Shadow fields, role escalation, and tampered timestamps are rejected", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ref = aliceDb.collection("users").doc(ALICE_UID);

  // Ghost field / privilege escalation
  await assertFails(ref.set(validProfile(ALICE_UID, { isAdmin: true })));
  // Wrong userId inside body
  await assertFails(ref.set(validProfile(BOB_UID)));
  // Future timestamp
  await assertFails(
    ref.set(validProfile(ALICE_UID, { createdAt: new Date(Date.now() + 60000) }))
  );
  // Create valid doc then attempt to mutate immutable createdAt
  await assertSucceeds(ref.set(validProfile(ALICE_UID)));
  await assertFails(
    ref.update({
      createdAt: new Date(Date.now() - 5000),
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Admin read requires verified email matching admin address", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set(validProfile(ALICE_UID))
  );

  // Unverified spoof attempt must FAIL
  const spoofDb = testEnv
    .authenticatedContext(BOB_UID, {
      email: "youssef4xk@gmail.com",
      email_verified: false,
    })
    .firestore();
  await assertFails(spoofDb.collection("users").doc(ALICE_UID).get());
  await assertFails(spoofDb.collection("users").get());

  // Verified admin succeeds
  const adminDb = testEnv
    .authenticatedContext(ADMIN_UID, {
      email: "youssef4xk@gmail.com",
      email_verified: true,
    })
    .firestore();
  await assertSucceeds(adminDb.collection("users").doc(ALICE_UID).get());
  await assertSucceeds(adminDb.collection("users").get());
});
