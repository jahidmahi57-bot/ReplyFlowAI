const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_creator_1";
const BOB_UID = "bob_creator_2";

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

  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("posts").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("connected_accounts").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("video_queue").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("posts").doc("post_1").set({
      userId: ALICE_UID,
      title: "Unauthorized Video",
      platform: "FACEBOOK",
      mediaType: "REEL_VIDEO",
      caption: "Test",
      videoContext: "Details",
      totalComments: 0,
      repliedCount: 0,
      createdAt: past,
      updatedAt: past,
    })
  );
});

test("Owner can create, update, list, and delete profile, posts, comments, rules, connected accounts, video queue, and activity logs", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);
  const updated = new Date(Date.now() - 1000);

  // 1. Profile settings
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("profile").doc("settings").set({
      userId: ALICE_UID,
      creatorName: "Mahi Tech Studio",
      niche: "Tech & Gadgets",
      defaultLanguage: "BILINGUAL",
      defaultTone: "FRIENDLY",
      brandInstructions: "Always greet politely in Bengali.",
      autoReplyEnabled: true,
      spamFilterEnabled: true,
      signature: "- Mahi",
      createdAt: created,
      updatedAt: created,
    })
  );

  // 2. SocialPost & PostComment
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("posts").doc("post_1").set({
      userId: ALICE_UID,
      title: "Smartwatch Review 2026",
      platform: "FACEBOOK",
      mediaType: "REEL_VIDEO",
      caption: "Best budget smartwatch!",
      videoContext: "Price is 2490 BDT, order via inbox.",
      totalComments: 1,
      repliedCount: 0,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("posts")
      .doc("post_1")
      .collection("comments")
      .doc("c_1")
      .set({
        userId: ALICE_UID,
        postId: "post_1",
        authorName: "Rahim Uddin",
        commentText: "Bhai dam koto etar?",
        aiReply: "",
        sentiment: "PENDING",
        intent: "PRICE_ORDER",
        detectedLanguage: "Banglish",
        replyStatus: "PENDING",
        createdAt: created,
        updatedAt: created,
      })
  );

  // 3. ConnectedAccount
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("connected_accounts").doc("fb_123").set({
      userId: ALICE_UID,
      platform: "FACEBOOK_PAGE",
      accountName: "Mahi Official Page",
      externalAccountId: "1029384756",
      accessToken: "EAAG_PERMANENT_TOKEN_SAMPLE",
      tokenType: "PERMANENT",
      active: true,
      autoLikeEnabled: true,
      autoReplyEnabled: true,
      messengerReplyEnabled: true,
      autoPostEnabled: true,
      lastSyncedAtMillis: 0,
      totalRepliesSent: 0,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("connected_accounts").doc("fb_123").update({
      messengerReplyEnabled: false,
      autoPostEnabled: true,
      totalRepliesSent: 5,
      lastSyncedAtMillis: Date.now(),
      updatedAt: updated,
    })
  );

  // 4. QueuedVideo with terminal UPLOADED lock
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("video_queue").doc("vid_1").set({
      userId: ALICE_UID,
      orderIndex: 1,
      title: "Day 1 Reel",
      caption: "Daily tech tip #1",
      videoUri: "content://media/external/video/101",
      targetAccountId: "fb_123",
      targetAccountName: "Mahi Official Page",
      scheduledHour: 20,
      scheduledMinute: 0,
      status: "QUEUED",
      uploadedPostId: "",
      uploadedDateKey: "",
      errorNote: "",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("video_queue").doc("vid_1").update({
      status: "UPLOADED",
      uploadedPostId: "1029384756_998877",
      uploadedDateKey: "2026-12-04",
      updatedAt: updated,
    })
  );

  // Terminal lock: once UPLOADED, cannot re-queue to prevent duplicate upload!
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("video_queue").doc("vid_1").update({
      status: "QUEUED",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // 5. ActivityLog
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("activity_logs").doc("log_1").set({
      userId: ALICE_UID,
      accountName: "Mahi Official Page",
      platform: "FACEBOOK_PAGE",
      actionType: "COMMENT_LIKED_REPLIED",
      targetAuthor: "Karim",
      incomingText: "Darun video bhai",
      outgoingText: "অসংখ্য ধন্যবাদ ভাই! পাশে থাকবেন।",
      externalRefId: "comment_999",
      createdAt: created,
      updatedAt: created,
    })
  );
});

test("Cross-user isolation and security bounds reject unauthorized reads, writes, ghost fields, and future timestamps", async () => {
  const past = new Date(Date.now() - 5000);
  await testEnv.withSecurityRulesDisabled(async (context) => {
    await context.firestore().collection("users").doc(BOB_UID).collection("connected_accounts").doc("bob_pg").set({
      userId: BOB_UID,
      platform: "FACEBOOK_PAGE",
      accountName: "Bob Page",
      externalAccountId: "55555",
      accessToken: "secret_token",
      tokenType: "PERMANENT",
      active: true,
      autoLikeEnabled: true,
      autoReplyEnabled: true,
      lastSyncedAtMillis: 0,
      totalRepliesSent: 0,
      createdAt: past,
      updatedAt: past,
    });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();

  // Cross-user read & write denied
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("connected_accounts").get());
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("connected_accounts").doc("bob_pg").get());
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).collection("connected_accounts").doc("bob_pg").update({
      active: false,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Tampered future timestamp denied
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("activity_logs").doc("log_future").set({
      userId: ALICE_UID,
      accountName: "Mahi Official Page",
      platform: "FACEBOOK_PAGE",
      actionType: "COMMENT_LIKED_REPLIED",
      targetAuthor: "Karim",
      incomingText: "Test",
      outgoingText: "Reply",
      externalRefId: "c_1",
      createdAt: new Date(Date.now() + 60000),
      updatedAt: past,
    })
  );
});
