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
    isEmailVerified: true,
    gradeOrGoal: "Grade 12",
    bio: "Studying for full marks",
    provider: "email",
    createdAt: past,
    updatedAt: past,
    ...overrides,
  };
}

function validPlanMeta(uid, overrides = {}) {
  return {
    userId: uid,
    yearTitle: "Grade 12 Science Year",
    strategySummary: "Steady weekly cadence.",
    totalWeeks: 36,
    targetHoursPerWeek: 12,
    lastUpdatedMs: Date.now() - 500,
    updatedAt: new Date(Date.now() - 500),
    ...overrides,
  };
}

function validSettings(uid, overrides = {}) {
  return {
    userId: uid,
    dailyEnabled: true,
    alarmStyle: false,
    dailyHour: 16,
    dailyMinute: 0,
    teacherRemindersEnabled: true,
    planStartDateMillis: Date.now() - 5000,
    maxDailyStudyMinutes: 120,
    coachCanEditPlan: true,
    preferredLanguage: "AUTO",
    lessonsJson: "[]",
    updatedAt: new Date(Date.now() - 500),
    ...overrides,
  };
}

function validBook(uid, overrides = {}) {
  return {
    userId: uid,
    localId: 1,
    title: "Physics Textbook",
    subject: "Physics",
    fileName: "physics.pdf",
    fileSizeBytes: 2048000,
    pageCount: 180,
    summary: "Mechanics, electricity, and optics.",
    chapterCount: 10,
    accentKey: "cyan",
    addedAtMs: Date.now() - 1000,
    updatedAt: new Date(Date.now() - 500),
    ...overrides,
  };
}

function validTask(uid, overrides = {}) {
  return {
    userId: uid,
    localId: 10,
    bookId: 1,
    bookTitle: "Physics Textbook",
    subject: "Physics",
    accentKey: "cyan",
    title: "Newton's Second Law",
    chapterName: "Forces",
    description: "Solve 15 practice problems.",
    term: "TERM_1",
    weekNumber: 2,
    estimatedMinutes: 60,
    taskType: "LEARN",
    priority: "CORE",
    isCompleted: false,
    aiExplanation: "F = m * a explains acceleration.",
    updatedAt: new Date(Date.now() - 500),
    ...overrides,
  };
}

function validCoachMessage(uid, overrides = {}) {
  return {
    userId: uid,
    localId: 5,
    role: "user",
    content: "Explain kinematics simply.",
    timestampMs: Date.now() - 1000,
    updatedAt: new Date(Date.now() - 500),
    ...overrides,
  };
}

function validFlashcard(uid, overrides = {}) {
  return {
    userId: uid,
    localId: 1,
    bookId: 1,
    subject: "Physics",
    chapterName: "Forces",
    frontQuestion: "What is Newton's Second Law?",
    backAnswer: "F = m * a.",
    createdAtMs: Date.now() - 1000,
    lastShownAtMs: 0,
    updatedAt: new Date(Date.now() - 500),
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

test("Unauthenticated user cannot read, list, or write profiles or backups", async () => {
  const db = testEnv.unauthenticatedContext().firestore();
  await assertFails(db.collection("users").doc(ALICE_UID).get());
  await assertFails(db.collection("users").get());
  await assertFails(db.collection("users").doc(ALICE_UID).set(validProfile(ALICE_UID)));
  await assertFails(db.collection("users").doc(ALICE_UID).collection("books").doc("1").get());
  await assertFails(db.collection("users").doc(ALICE_UID).collection("tasks").doc("10").set(validTask(ALICE_UID)));
  await assertFails(db.collection("users").doc(ALICE_UID).collection("appData").doc("planMeta").get());
});

test("Owner can create, read, update, and delete own verified email UserProfile", async () => {
  const aliceDb = testEnv
    .authenticatedContext(ALICE_UID, { email: "student@example.com", email_verified: true })
    .firestore();
  const ref = aliceDb.collection("users").doc(ALICE_UID);

  await assertSucceeds(ref.set(validProfile(ALICE_UID)));
  await assertSucceeds(ref.get());
  await assertSucceeds(
    ref.update({
      displayName: "Alice Updated",
      gradeOrGoal: "University Prep",
      bio: "Daily streaks",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertSucceeds(ref.delete());
});

test("Owner can back up and restore planMeta, settings, avatar, books, tasks, and coachMessages", async () => {
  const aliceDb = testEnv
    .authenticatedContext(ALICE_UID, { email: "alice@example.com", email_verified: true })
    .firestore();
  const root = aliceDb.collection("users").doc(ALICE_UID);

  await assertSucceeds(root.collection("appData").doc("planMeta").set(validPlanMeta(ALICE_UID)));
  await assertSucceeds(root.collection("appData").doc("planMeta").get());

  await assertSucceeds(root.collection("appData").doc("settings").set(validSettings(ALICE_UID)));
  await assertSucceeds(root.collection("appData").doc("settings").get());

  await assertSucceeds(
    root.collection("appData").doc("avatar").set({
      userId: ALICE_UID,
      imageBase64: "iVBORw0KGgo=",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertSucceeds(root.collection("appData").doc("avatar").get());

  await assertSucceeds(root.collection("books").doc("1").set(validBook(ALICE_UID)));
  await assertSucceeds(root.collection("books").get());

  await assertSucceeds(root.collection("tasks").doc("10").set(validTask(ALICE_UID)));
  await assertSucceeds(root.collection("tasks").get());

  await assertSucceeds(root.collection("coachMessages").doc("5").set(validCoachMessage(ALICE_UID)));
  await assertSucceeds(root.collection("coachMessages").get());

  await assertSucceeds(root.collection("tasks").doc("10").delete());
  await assertSucceeds(root.collection("books").doc("1").delete());
});

test("Cross-user isolation blocks Bob from Alice profile and all backup subcollections", async () => {
  const aliceDb = testEnv
    .authenticatedContext(ALICE_UID, { email: "alice@example.com", email_verified: true })
    .firestore();
  const bobDb = testEnv
    .authenticatedContext(BOB_UID, { email: "bob@example.com", email_verified: true })
    .firestore();

  const aliceRoot = aliceDb.collection("users").doc(ALICE_UID);
  const bobView = bobDb.collection("users").doc(ALICE_UID);

  await assertSucceeds(aliceRoot.set(validProfile(ALICE_UID, { email: "alice@example.com" })));
  await assertSucceeds(aliceRoot.collection("books").doc("1").set(validBook(ALICE_UID)));
  await assertSucceeds(aliceRoot.collection("tasks").doc("10").set(validTask(ALICE_UID)));
  await assertSucceeds(aliceRoot.collection("coachMessages").doc("5").set(validCoachMessage(ALICE_UID)));
  await assertSucceeds(aliceRoot.collection("appData").doc("settings").set(validSettings(ALICE_UID)));

  await assertFails(bobView.get());
  await assertFails(bobView.collection("books").doc("1").get());
  await assertFails(bobView.collection("books").doc("2").set(validBook(BOB_UID)));
  await assertFails(bobView.collection("tasks").doc("10").get());
  await assertFails(bobView.collection("tasks").doc("10").delete());
  await assertFails(bobView.collection("coachMessages").doc("5").get());
  await assertFails(bobView.collection("appData").doc("settings").get());
});

test("Invalid backup payloads and shadow fields are rejected", async () => {
  const aliceDb = testEnv
    .authenticatedContext(ALICE_UID, { email: "alice@example.com", email_verified: true })
    .firestore();
  const root = aliceDb.collection("users").doc(ALICE_UID);

  await assertFails(root.set(validProfile(ALICE_UID, { password: "secret" })));
  await assertFails(root.set(validProfile(BOB_UID)));
  const unverifiedDb = testEnv
    .authenticatedContext(ALICE_UID, { email: "student@example.com", email_verified: false })
    .firestore();
  await assertFails(
    unverifiedDb.collection("users").doc(ALICE_UID).set(validProfile(ALICE_UID, { isEmailVerified: true }))
  );
  await assertFails(root.collection("appData").doc("planMeta").set(validPlanMeta(ALICE_UID, { totalWeeks: 999 })));
  await assertFails(root.collection("appData").doc("settings").set(validSettings(ALICE_UID, { preferredLanguage: "FRENCH" })));
  await assertFails(root.collection("appData").doc("settings").set(validSettings(ALICE_UID, { gender: "unknown" })));
  await assertFails(root.collection("appData").doc("settings").set(validSettings(ALICE_UID, { age: 150 })));
  await assertFails(root.collection("appData").doc("settings").set(validSettings(ALICE_UID, { wakeUpHour: 25 })));
  await assertFails(root.collection("appData").doc("settings").set(validSettings(ALICE_UID, { sleepMinute: 60 })));
  await assertFails(root.collection("appData").doc("settings").set(validSettings(ALICE_UID, { studyYearEndDateMillis: -1 })));
  await assertSucceeds(
    root.collection("appData").doc("settings").set(
      validSettings(ALICE_UID, {
        wakeUpAlarmEnabled: true,
        wakeUpHour: 7,
        wakeUpMinute: 30,
        sleepAlarmEnabled: true,
        sleepHour: 23,
        sleepMinute: 0,
        studyYearEndDateMillis: Date.now() + 10000000,
        numberOfTerms: 4,
        missedTaskReminderEnabled: true,
        missedTaskHour: 21,
        missedTaskMinute: 0,
        flashcardReminderEnabled: true,
        flashcardHour: 19,
        flashcardMinute: 30,
        gender: "male",
        age: 17,
        onboardingCompleted: true,
        studiedSecondsDateKey: "2026-12-29",
        studiedSecondsToday: 1800,
      })
    )
  );
  await assertFails(
    root.collection("appData").doc("settings").set(
      validSettings(ALICE_UID, { studiedSecondsToday: 90000 })
    )
  );
  await assertFails(
    root.collection("appData").doc("settings").set(
      validSettings(ALICE_UID, { numberOfTerms: 5 })
    )
  );
  await assertFails(
    root.collection("appData").doc("settings").set(
      validSettings(ALICE_UID, { missedTaskHour: 24 })
    )
  );
  await assertSucceeds(
    root.collection("books").doc("2").set(
      validBook(ALICE_UID, {
        localId: 2,
        assignedTerm: "TERM_1",
        teacherCoveredTopics: "Chapters 1 and 2",
      })
    )
  );
  await assertFails(
    root.collection("books").doc("3").set(
      validBook(ALICE_UID, { localId: 3, assignedTerm: "TERM_9" })
    )
  );
  await assertSucceeds(
    root.collection("tasks").doc("11").set(
      validTask(ALICE_UID, {
        localId: 11,
        term: "TERM_4",
        examPassed: true,
        lastExamScorePercent: 85,
        teacherCovered: true,
      })
    )
  );
  await assertFails(
    root.collection("tasks").doc("12").set(
      validTask(ALICE_UID, { localId: 12, lastExamScorePercent: 120 })
    )
  );
  await assertSucceeds(
    root.collection("coachMessages").doc("6").set(
      validCoachMessage(ALICE_UID, {
        planDiffJson: '{"summary":"1 change","entries":[]}',
        sessionId: "chat_abc123",
        attachmentName: "chapter1.pdf",
        imageUrlsJson: '["https://example.com/diagram.png"]',
      })
    )
  );
  await assertSucceeds(root.collection("flashcards").doc("1").set(validFlashcard(ALICE_UID)));
  await assertSucceeds(root.collection("flashcards").get());
  await assertSucceeds(root.collection("flashcards").doc("1").delete());
  await assertFails(root.collection("flashcards").doc("2").set(validFlashcard(ALICE_UID, { extra: true })));
  await assertFails(root.collection("books").doc("1").set(validBook(ALICE_UID, { extraField: "bad" })));
  await assertFails(root.collection("tasks").doc("10").set(validTask(ALICE_UID, { term: "TERM_9" })));
  await assertFails(root.collection("coachMessages").doc("5").set(validCoachMessage(ALICE_UID, { role: "system" })));
  // Chapter teacher-done updates & boundaries
  await assertSucceeds(
    root.collection("books").doc("2").set(
      validBook(ALICE_UID, { localId: 2, teacherCoveredTopics: "A".repeat(2000) })
    )
  );
  await assertFails(
    root.collection("books").doc("2").set(
      validBook(ALICE_UID, { localId: 2, teacherCoveredTopics: "A".repeat(2001) })
    )
  );
  await assertSucceeds(
    root.collection("tasks").doc("11").set(
      validTask(ALICE_UID, { localId: 11, teacherCovered: false })
    )
  );
  await assertSucceeds(
    root.collection("appData").doc("planMeta").set(
      validPlanMeta(ALICE_UID, { targetHoursPerWeek: 60 })
    )
  );
  await assertFails(
    root.collection("appData").doc("planMeta").set(
      validPlanMeta(ALICE_UID, { targetHoursPerWeek: 61 })
    )
  );
});

test("Admin read requires verified email matching admin address", async () => {
  const aliceDb = testEnv
    .authenticatedContext(ALICE_UID, { email: "student@example.com", email_verified: true })
    .firestore();
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set(validProfile(ALICE_UID))
  );

  const spoofDb = testEnv
    .authenticatedContext(BOB_UID, {
      email: "youssef4xk@gmail.com",
      email_verified: false,
    })
    .firestore();
  await assertFails(spoofDb.collection("users").doc(ALICE_UID).get());
  await assertFails(spoofDb.collection("users").get());

  const adminDb = testEnv
    .authenticatedContext(ADMIN_UID, {
      email: "youssef4xk@gmail.com",
      email_verified: true,
    })
    .firestore();
  await assertSucceeds(adminDb.collection("users").doc(ALICE_UID).get());
  await assertSucceeds(adminDb.collection("users").get());
});
