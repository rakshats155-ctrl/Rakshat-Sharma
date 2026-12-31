const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_123";
const BOB_UID = "bob_uid_456";
const CHARLIE_UID = "charlie_uid_789";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

const pastDate = (ms = 5000) => new Date(Date.now() - ms);
const futureDate = () => new Date(Date.now() + 60000);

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

test("Unauthenticated users are denied everywhere", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection("directory").where("discoverable", "==", true).get());
  await assertFails(unauth.collection("chats").where("memberUids", "array-contains", ALICE_UID).get());
  await assertFails(unauth.collection("calls").where("memberUids", "array-contains", ALICE_UID).get());
  await assertFails(unauth.collection("users").doc(ALICE_UID).collection("private").doc("info").get());
});

test("Directory profile & private PII isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = pastDate();

  await assertSucceeds(
    aliceDb.collection("directory").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice Lin",
      handle: "alicelin",
      avatarColorHex: "#0B7A6B",
      discoverable: true,
      online: true,
      statusText: "Available",
      lastSeen: now,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Ghost / PII field rejected on directory
  await assertFails(
    aliceDb.collection("directory").doc(ALICE_UID).update({
      email: "alice@example.com",
      updatedAt: pastDate(1000),
    })
  );

  // Private PII doc writable and readable only by owner
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("private").doc("info").set({
      userId: ALICE_UID,
      email: "alice@example.com",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("private").doc("info").get()
  );

  // Bob can discover Alice via filtered directory query, unfiltered fails
  await assertSucceeds(
    bobDb.collection("directory").where("discoverable", "==", true).get()
  );
  await assertFails(bobDb.collection("directory").get());

  // Bob cannot overwrite Alice's profile
  await assertFails(
    bobDb.collection("directory").doc(ALICE_UID).update({
      displayName: "Hacked",
      updatedAt: pastDate(1000),
    })
  );
});

test("Chats, messages, voice notes, chunks, and cross-user isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const now = pastDate();
  const chatId = `dm_${ALICE_UID}_${BOB_UID}`;

  await assertSucceeds(
    aliceDb.collection("chats").doc(chatId).set({
      type: "direct",
      title: "",
      memberUids: [ALICE_UID, BOB_UID],
      memberNames: { [ALICE_UID]: "Alice Lin", [BOB_UID]: "Bob Carter" },
      lastMessageText: "",
      lastMessageType: "none",
      lastMessageSenderId: ALICE_UID,
      lastMessageAt: now,
      unreadBy: [],
      typingUids: [],
      pinnedBy: [],
      createdBy: ALICE_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Member query succeeds; unfiltered query and outsider fail
  await assertSucceeds(
    bobDb.collection("chats").where("memberUids", "array-contains", BOB_UID).get()
  );
  await assertFails(aliceDb.collection("chats").get());
  await assertFails(charlieDb.collection("chats").doc(chatId).get());

  // Voice message create succeeds with server-bound timestamp and denormalized memberUids
  const msgRef = aliceDb.collection("chats").doc(chatId).collection("messages").doc("msg_1");
  await assertSucceeds(
    msgRef.set({
      chatId,
      senderId: ALICE_UID,
      senderName: "Alice Lin",
      memberUids: [ALICE_UID, BOB_UID],
      type: "voice",
      text: "Voice message",
      attachmentName: "voice_note.m4a",
      attachmentMime: "audio/mp4",
      attachmentSize: 2048,
      attachmentChunkCount: 1,
      voiceDurationMs: 4200,
      voiceWaveform: [12, 48, 76, 35, 90, 22],
      readBy: [ALICE_UID],
      reactions: {},
      edited: false,
      deleted: false,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Chunk upload succeeds for sender, denied for outsider
  await assertSucceeds(
    msgRef.collection("chunks").doc("chunk_0").set({
      memberUids: [ALICE_UID, BOB_UID],
      senderId: ALICE_UID,
      index: 0,
      data: "AAAAIGZ0eXBNNEEg",
      createdAt: now,
    })
  );
  await assertFails(charlieDb.collection("chats").doc(chatId).collection("messages").doc("msg_1").get());
  await assertFails(msgRef.collection("chunks").doc("chunk_bad").set({
    memberUids: [ALICE_UID, BOB_UID],
    senderId: BOB_UID, // mismatched senderId
    index: 1,
    data: "AAAA",
    createdAt: now,
  }));

  // Bob can react & mark read; cannot edit Alice's text
  await assertSucceeds(
    bobDb.collection("chats").doc(chatId).collection("messages").doc("msg_1").update({
      readBy: [ALICE_UID, BOB_UID],
      reactions: { [BOB_UID]: "🔥" },
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(
    bobDb.collection("chats").doc(chatId).collection("messages").doc("msg_1").update({
      text: "Tampered",
      updatedAt: pastDate(1000),
    })
  );

  // Extra @DocumentId `id` field rejected
  await assertFails(
    aliceDb.collection("chats").doc(chatId).collection("messages").doc("msg_id_bad").set({
      id: "msg_id_bad",
      chatId,
      senderId: ALICE_UID,
      senderName: "Alice Lin",
      memberUids: [ALICE_UID, BOB_UID],
      type: "text",
      text: "Hi",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Future timestamp rejected
  await assertFails(
    aliceDb.collection("chats").doc(chatId).collection("messages").doc("msg_future").set({
      chatId,
      senderId: ALICE_UID,
      senderName: "Alice Lin",
      memberUids: [ALICE_UID, BOB_UID],
      type: "text",
      text: "From future",
      createdAt: futureDate(),
      updatedAt: futureDate(),
    })
  );
});

test("Voice & Video call signaling and terminal state lock", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const now = pastDate();

  const callRef = aliceDb.collection("calls").doc("call_1");
  await assertSucceeds(
    callRef.set({
      callerId: ALICE_UID,
      callerName: "Alice Lin",
      calleeId: BOB_UID,
      calleeName: "Bob Carter",
      memberUids: [ALICE_UID, BOB_UID],
      chatId: `dm_${ALICE_UID}_${BOB_UID}`,
      kind: "video",
      status: "ringing",
      sdpOffer: "v=0...",
      callerMuted: false,
      calleeMuted: false,
      callerVideoOff: false,
      calleeVideoOff: false,
      durationSec: 0,
      createdAt: now,
      updatedAt: now,
    })
  );

  // ICE candidate exchange
  await assertSucceeds(
    callRef.collection("candidates").doc("cand_1").set({
      senderId: ALICE_UID,
      memberUids: [ALICE_UID, BOB_UID],
      sdpMid: "0",
      sdpMLineIndex: 0,
      candidate: "candidate:1 1 UDP 2122252543 192.168.1.2 54321 typ host",
      createdAt: now,
    })
  );

  // Outsider denied
  await assertFails(charlieDb.collection("calls").doc("call_1").get());

  // Bob accepts and adds answer
  await assertSucceeds(
    bobDb.collection("calls").doc("call_1").update({
      status: "accepted",
      sdpAnswer: "v=0...",
      updatedAt: pastDate(1000),
    })
  );

  // Alice ends call
  await assertSucceeds(
    callRef.update({
      status: "ended",
      durationSec: 42,
      updatedAt: pastDate(500),
    })
  );

  // Terminal state lock: ended call cannot be modified again
  await assertFails(
    bobDb.collection("calls").doc("call_1").update({
      status: "accepted",
      updatedAt: pastDate(100),
    })
  );
});
