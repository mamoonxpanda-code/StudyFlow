const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_studyflow_123";
const BOB_UID = "bob_studyflow_456";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastDate(offsetMs = 5000) {
  return new Date(Date.now() - offsetMs);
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

test("Unauthenticated user: denied read and write across user profile and subcollections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const now = pastDate();

  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("semesters").get()
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Hacker",
      dailyLectureTarget: 4,
      studyDaysMask: 63,
      themeMode: "MIDNIGHT",
      streakDays: 0,
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("UserProfile: owner create/update succeeds; cross-user read, ghost field, and list fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = pastDate(10000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice Student",
      email: "alice@example.com",
      dailyLectureTarget: 5,
      studyDaysMask: 63,
      themeMode: "MIDNIGHT",
      streakDays: 3,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      dailyLectureTarget: 6,
      streakDays: 4,
      updatedAt: pastDate(1000),
    })
  );

  // Cross-user PII read & write denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      displayName: "Hijacked",
      updatedAt: pastDate(500),
    })
  );

  // Blanket list on /users denied
  await assertFails(aliceDb.collection("users").get());

  // Shadow/ghost field denied
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: pastDate(500),
    })
  );

  // Future timestamp denied
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      dailyLectureTarget: 7,
      updatedAt: new Date(Date.now() + 60000),
    })
  );
});

test("Syllabus hierarchy (Semester -> Subject -> Unit -> Chapter -> Lecture): full CRUD & parity", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = pastDate(10000);
  const root = aliceDb.collection("users").doc(ALICE_UID);

  await assertSucceeds(
    root.collection("semesters").doc("sem_1").set({
      userId: ALICE_UID,
      name: "Fall 2026",
      startDate: "2026-09-01",
      targetEndDate: "2026-12-20",
      archived: false,
      active: true,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    root.collection("subjects").doc("sub_1").set({
      userId: ALICE_UID,
      semesterId: "sem_1",
      name: "Algorithms",
      code: "CS301",
      priority: "HIGH",
      colorHex: "#00A3FF",
      sortOrder: 0,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    root.collection("units").doc("unit_1").set({
      userId: ALICE_UID,
      semesterId: "sem_1",
      subjectId: "sub_1",
      title: "Graph Theory",
      sortOrder: 0,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    root.collection("chapters").doc("chap_1").set({
      userId: ALICE_UID,
      semesterId: "sem_1",
      subjectId: "sub_1",
      unitId: "unit_1",
      title: "Shortest Paths",
      sortOrder: 0,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    root.collection("lectures").doc("lec_1").set({
      userId: ALICE_UID,
      semesterId: "sem_1",
      subjectId: "sub_1",
      unitId: "unit_1",
      chapterId: "chap_1",
      title: "Dijkstra Algorithm",
      description: "Greedy relaxation with min-heap",
      durationLabel: "45m",
      completed: false,
      sortOrder: 0,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Partial update lecture completion
  await assertSucceeds(
    root.collection("lectures").doc("lec_1").update({
      completed: true,
      completedAt: Date.now(),
      updatedAt: pastDate(1000),
    })
  );

  // List subcollection succeeds for owner, fails for Bob
  await assertSucceeds(root.collection("lectures").get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("lectures").get()
  );

  // Reject immutable createdAt mutation
  await assertFails(
    root.collection("lectures").doc("lec_1").update({
      createdAt: pastDate(500),
      updatedAt: pastDate(500),
    })
  );

  // Reject extra @DocumentId 'id' field on create
  await assertFails(
    root.collection("subjects").doc("sub_2").set({
      id: "sub_2",
      userId: ALICE_UID,
      semesterId: "sem_1",
      name: "Bad Subject",
      priority: "LOW",
      colorHex: "#00A3FF",
      sortOrder: 1,
      createdAt: created,
      updatedAt: created,
    })
  );
});

test("Planner, Tasks, Revisions, Notes, Bookmarks, Preferences, Analytics & Backups: valid CRUD and bounds", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = pastDate(10000);
  const root = aliceDb.collection("users").doc(ALICE_UID);

  await assertSucceeds(
    root.collection("daily_plans").doc("plan_2026_12_08").set({
      userId: ALICE_UID,
      semesterId: "sem_1",
      planDate: "2026-12-08",
      targetCount: 4,
      completedCount: 1,
      recalculated: false,
      timezoneId: "UTC",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    root.collection("planned_lectures").doc("pl_1").set({
      userId: ALICE_UID,
      dailyPlanId: "plan_2026_12_08",
      lectureId: "lec_1",
      subjectId: "sub_1",
      planDate: "2026-12-08",
      completed: false,
      carriedOver: false,
      sortOrder: 0,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    root.collection("tasks").doc("task_1").set({
      userId: ALICE_UID,
      semesterId: "sem_1",
      subjectId: "sub_1",
      title: "Submit Lab 4",
      dueDate: "2026-12-12",
      taskType: "DEADLINE",
      priority: "HIGH",
      completed: false,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    root.collection("revisions").doc("rev_1").set({
      userId: ALICE_UID,
      semesterId: "sem_1",
      subjectId: "sub_1",
      lectureId: "lec_1",
      lectureTitle: "Dijkstra Algorithm",
      scheduledDate: "2026-12-10",
      completed: false,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    root.collection("notes").doc("note_1").set({
      userId: ALICE_UID,
      semesterId: "sem_1",
      subjectId: "sub_1",
      lectureId: "lec_1",
      title: "Heap complexity",
      content: "O((V + E) log V) using binary heap.",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    root.collection("bookmarks").doc("bm_1").set({
      userId: ALICE_UID,
      semesterId: "sem_1",
      subjectId: "sub_1",
      lectureId: "lec_1",
      lectureTitle: "Dijkstra Algorithm",
      label: "Exam key topic",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    root.collection("notification_preferences").doc("default").set({
      userId: ALICE_UID,
      dailyPlanEnabled: true,
      pendingLectureEnabled: true,
      pendingLectureHour: 9,
      pendingLectureMinute: 0,
      revisionDueEnabled: true,
      revisionDueHour: 10,
      deadlineEnabled: true,
      dailySummaryEnabled: true,
      dailySummaryHour: 21,
      missedTargetEnabled: true,
      missedTargetFirstHour: 14,
      missedTargetSecondHour: 19,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    root.collection("analytics_snapshots").doc("snap_2026_12_08").set({
      userId: ALICE_UID,
      semesterId: "sem_1",
      snapshotDate: "2026-12-08",
      completedLectures: 12,
      totalLectures: 40,
      completedRevisions: 3,
      progressPercent: 30,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    root.collection("backup_metadata").doc("bkp_1").set({
      userId: ALICE_UID,
      label: "Manual Cloud Backup",
      recordCount: 54,
      deviceName: "Pixel 9",
      backupAt: Date.now(),
      createdAt: created,
      updatedAt: created,
    })
  );

  // Invalid enum rejected
  await assertFails(
    root.collection("tasks").doc("task_bad").set({
      userId: ALICE_UID,
      semesterId: "sem_1",
      title: "Bad Type",
      dueDate: "2026-12-12",
      taskType: "INVALID_TYPE",
      priority: "HIGH",
      completed: false,
      createdAt: created,
      updatedAt: created,
    })
  );
});
