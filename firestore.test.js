const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_owner_101";
const BOB_UID = "bob_recipient_202";
const CHARLIE_UID = "charlie_intruder_303";

const ALICE_EMAIL_HASH = "a".repeat(64);
const BOB_EMAIL_HASH = "b".repeat(64);
const FAKE_PUBKEY = "MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEA" + "A".repeat(120);
const FAKE_ENVELOPE = "WrappedAESKeyBase64Envelope" + "E".repeat(120);
const FAKE_SHA256 = "0123456789abcdef".repeat(4);
const FAKE_IV = "MTIzNDU2Nzg5MDEy";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastTime(msAgo = 5000) {
  return new Date(Date.now() - msAgo);
}

function futureTime(msAhead = 3600000) {
  return new Date(Date.now() + msAhead);
}

function buildUserProfile(uid, emailHash, email = "alice@example.com") {
  const ts = pastTime();
  return {
    uid,
    fullName: "Alice Cryptographer",
    username: "alice_sec",
    email,
    emailHash,
    emailVerified: true,
    role: "USER",
    publicKeyBase64: FAKE_PUBKEY,
    keyFingerprint: "AB:CD:EF:12:34:56:78:90",
    keyAlgorithm: "RSA/ECB/OAEPWithSHA-256AndMGF1Padding",
    termsAccepted: true,
    onboardingCompleted: true,
    createdAt: ts,
    updatedAt: ts,
  };
}

function buildEncryptedFile(ownerId, overrides = {}) {
  const ts = pastTime();
  return {
    ownerId,
    ownerName: "Alice Cryptographer",
    ownerEmail: "alice@example.com",
    fileName: "thesis_confidential.pdf",
    description: "Encrypted academic dataset",
    mimeType: "application/pdf",
    originalSizeBytes: 102400,
    encryptedSizeBytes: 102416,
    chunkCount: 1,
    algorithm: "AES/GCM/NoPadding",
    ivBase64: FAKE_IV,
    ciphertextSha256: FAKE_SHA256,
    ownerKeyEnvelope: FAKE_ENVELOPE,
    activeRecipientUids: [],
    editRecipientUids: [],
    reshareRecipientUids: [],
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
  };
}

function buildSharePermission(fileId, ownerId, recipientUid, overrides = {}) {
  const ts = pastTime();
  return {
    fileId,
    fileName: "thesis_confidential.pdf",
    mimeType: "application/pdf",
    originalSizeBytes: 102400,
    ownerId,
    ownerName: "Alice Cryptographer",
    ownerEmail: "alice@example.com",
    grantedByUid: ownerId,
    recipientUid,
    recipientName: "Bob Researcher",
    recipientEmail: "bob@example.com",
    permissions: ["VIEW", "DOWNLOAD"],
    recipientKeyEnvelope: FAKE_ENVELOPE,
    status: "ACTIVE",
    createdAt: ts,
    updatedAt: ts,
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

// 1. UNAUTHENTICATED DENIAL
test("Unauthenticated user: denied across all collections", async () => {
  const db = testEnv.unauthenticatedContext().firestore();
  await assertFails(db.collection("users").doc(ALICE_UID).get());
  await assertFails(db.collection("user_lookup").doc(ALICE_EMAIL_HASH).get());
  await assertFails(db.collection("encrypted_files").where("ownerId", "==", ALICE_UID).get());
  await assertFails(db.collection("share_permissions").where("ownerId", "==", ALICE_UID).get());
  await assertFails(db.collection("audit_logs").where("actorUid", "==", ALICE_UID).get());
});

// 2. USER PROFILE PII ISOLATION & ANTI-ADMIN ESCALATION
test("User profile: owner create/read/update succeeds; admin escalation & cross-user read fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  // Reject self-assigned ADMIN role
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).set({
      ...buildUserProfile(ALICE_UID, ALICE_EMAIL_HASH),
      role: "ADMIN",
    })
  );

  // Reject ghost/shadow field injection
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).set({
      ...buildUserProfile(ALICE_UID, ALICE_EMAIL_HASH),
      isAdmin: true,
    })
  );

  // Valid owner create
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set(buildUserProfile(ALICE_UID, ALICE_EMAIL_HASH))
  );

  // Owner read & partial update succeed
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).get());
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      fullName: "Alice Updated",
      updatedAt: pastTime(1000),
    })
  );

  // Cross-user read & collection list denied (PII isolation)
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(aliceDb.collection("users").get());
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      role: "ADMIN",
      updatedAt: pastTime(500),
    })
  );
});

// 3. PRIVACY-PRESERVING USER LOOKUP (EXACT GET ONLY, NO LIST)
test("User lookup: exact email-hash get succeeds; list scraping fails", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = pastTime();

  await assertSucceeds(
    aliceDb.collection("user_lookup").doc(ALICE_EMAIL_HASH).set({
      uid: ALICE_UID,
      displayName: "Alice Cryptographer",
      username: "alice_sec",
      emailHash: ALICE_EMAIL_HASH,
      publicKeyBase64: FAKE_PUBKEY,
      keyFingerprint: "AB:CD:EF:12:34:56:78:90",
      emailVerified: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Bob can look up Alice by exact hash
  await assertSucceeds(bobDb.collection("user_lookup").doc(ALICE_EMAIL_HASH).get());
  // Nobody can list/scrape user_lookup
  await assertFails(bobDb.collection("user_lookup").get());
  // Bob cannot overwrite Alice's lookup entry
  await assertFails(
    bobDb.collection("user_lookup").doc(ALICE_EMAIL_HASH).update({
      displayName: "Hijacked",
      updatedAt: pastTime(500),
    })
  );
});

// 4. ENCRYPTED FILE OWNERSHIP, CHUNK ACCESS, SHARING, EXPIRY & REVOCATION
test("Encrypted files & chunks: owner & active recipient allowed; intruder, revoked & expired denied", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const fileId = "file_aes_001";
  const shareId = `${fileId}_${BOB_UID}`;

  // Owner creates file + chunk atomically via batch
  const batch = aliceDb.batch();
  const fileRef = aliceDb.collection("encrypted_files").doc(fileId);
  const chunkRef = fileRef.collection("chunks").doc("chunk_0");
  batch.set(fileRef, buildEncryptedFile(ALICE_UID));
  batch.set(chunkRef, {
    fileId,
    ownerId: ALICE_UID,
    chunkIndex: 0,
    payloadBase64: "ChQeKDI8RkBKU1ZaY2ZnbA==",
    createdAt: pastTime(),
  });
  await assertSucceeds(batch.commit());

  // Owner can read file & chunk, and filtered list succeeds
  await assertSucceeds(fileRef.get());
  await assertSucceeds(chunkRef.get());
  await assertSucceeds(aliceDb.collection("encrypted_files").where("ownerId", "==", ALICE_UID).get());

  // Unfiltered list fails
  await assertFails(aliceDb.collection("encrypted_files").get());
  // Chunk list is strictly forbidden
  await assertFails(fileRef.collection("chunks").get());

  // Unauthorized users (Bob before share, Charlie) denied on metadata & chunk
  await assertFails(bobDb.collection("encrypted_files").doc(fileId).get());
  await assertFails(bobDb.collection("encrypted_files").doc(fileId).collection("chunks").doc("chunk_0").get());
  await assertFails(charlieDb.collection("encrypted_files").doc(fileId).get());

  // Owner shares file with Bob (active, expires in future)
  await assertSucceeds(
    aliceDb.collection("share_permissions").doc(shareId).set(
      buildSharePermission(fileId, ALICE_UID, BOB_UID, { expiresAt: futureTime() })
    )
  );
  await assertSucceeds(
    fileRef.update({
      activeRecipientUids: [BOB_UID],
      updatedAt: pastTime(1000),
    })
  );

  // Authorized recipient Bob can now read metadata, list shared files, and download encrypted chunk
  await assertSucceeds(bobDb.collection("encrypted_files").doc(fileId).get());
  await assertSucceeds(
    bobDb.collection("encrypted_files").where("activeRecipientUids", "array-contains", BOB_UID).get()
  );
  await assertSucceeds(
    bobDb.collection("encrypted_files").doc(fileId).collection("chunks").doc("chunk_0").get()
  );

  // Recipient Bob CANNOT modify his own permissions or edit metadata without EDIT_METADATA
  await assertFails(
    bobDb.collection("share_permissions").doc(shareId).update({
      permissions: ["VIEW", "DOWNLOAD", "EDIT_METADATA", "RESHARE"],
      updatedAt: pastTime(500),
    })
  );
  await assertFails(
    bobDb.collection("encrypted_files").doc(fileId).update({
      fileName: "tampered.pdf",
      updatedAt: pastTime(500),
    })
  );

  // Charlie STILL cannot read Bob's share or Alice's file
  await assertFails(charlieDb.collection("share_permissions").doc(shareId).get());
  await assertFails(charlieDb.collection("encrypted_files").doc(fileId).collection("chunks").doc("chunk_0").get());

  // Owner revokes Bob's permission -> Bob is IMMEDIATELY blocked from downloading chunks
  await assertSucceeds(
    aliceDb.collection("share_permissions").doc(shareId).update({
      status: "REVOKED",
      revokedAt: pastTime(500),
      updatedAt: pastTime(500),
    })
  );
  await assertSucceeds(
    fileRef.update({
      activeRecipientUids: [],
      updatedAt: pastTime(400),
    })
  );
  await assertFails(bobDb.collection("encrypted_files").doc(fileId).get());
  await assertFails(
    bobDb.collection("encrypted_files").doc(fileId).collection("chunks").doc("chunk_0").get()
  );
});

// 5. EXPIRED PERMISSION BACKEND ENFORCEMENT
test("Expired share permission: backend immediately blocks chunk read even if activeRecipientUids not yet cleaned", async () => {
  const fileId = "file_exp_002";
  const shareId = `${fileId}_${BOB_UID}`;

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const adminDb = ctx.firestore();
    await adminDb.collection("encrypted_files").doc(fileId).set(
      buildEncryptedFile(ALICE_UID, { activeRecipientUids: [BOB_UID] })
    );
    await adminDb.collection("encrypted_files").doc(fileId).collection("chunks").doc("chunk_0").set({
      fileId,
      ownerId: ALICE_UID,
      chunkIndex: 0,
      payloadBase64: "AQIDBAUGBwg=",
      createdAt: pastTime(10000),
    });
    await adminDb.collection("share_permissions").doc(shareId).set(
      buildSharePermission(fileId, ALICE_UID, BOB_UID, {
        status: "ACTIVE",
        expiresAt: pastTime(2000), // Already expired!
      })
    );
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(
    bobDb.collection("encrypted_files").doc(fileId).collection("chunks").doc("chunk_0").get()
  );
});

// 6. IMMUTABLE AUDIT LOGS & ACCESS SCOPING
test("Audit logs: append-only creation succeeds; updates, deletes, and cross-user reads fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();

  const logPayload = {
    actorUid: BOB_UID,
    actorEmail: "bob@example.com",
    fileOwnerUid: ALICE_UID,
    fileId: "file_aes_001",
    fileName: "thesis_confidential.pdf",
    eventType: "FILE_DECRYPTED",
    status: "SUCCESS",
    summary: "Recipient decrypted shared file",
    createdAt: pastTime(),
  };

  // Bob logs his decryption event on Alice's file
  await assertSucceeds(bobDb.collection("audit_logs").doc("log_001").set(logPayload));

  // Bob (actor) and Alice (file owner) can both view this audit log
  await assertSucceeds(bobDb.collection("audit_logs").doc("log_001").get());
  await assertSucceeds(aliceDb.collection("audit_logs").doc("log_001").get());
  await assertSucceeds(bobDb.collection("audit_logs").where("actorUid", "==", BOB_UID).get());
  await assertSucceeds(aliceDb.collection("audit_logs").where("fileOwnerUid", "==", ALICE_UID).get());

  // Charlie cannot read Alice/Bob's audit log
  await assertFails(charlieDb.collection("audit_logs").doc("log_001").get());
  await assertFails(charlieDb.collection("audit_logs").get());

  // Nobody can update or delete an audit log (immutable trail)
  await assertFails(
    bobDb.collection("audit_logs").doc("log_001").update({ summary: "Erased tracks" })
  );
  await assertFails(aliceDb.collection("audit_logs").doc("log_001").delete());
});

// 7. EDIT_METADATA AND RESHARE RECIPIENT PERMISSION RULES
test("Authorized editor can update fileName/description only; cannot alter ownerKeyEnvelope or ownerId", async () => {
  const fileId = "file_edit_003";
  const shareId = `${fileId}_${BOB_UID}`;

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const adminDb = ctx.firestore();
    await adminDb.collection("encrypted_files").doc(fileId).set(
      buildEncryptedFile(ALICE_UID, {
        activeRecipientUids: [BOB_UID],
        editRecipientUids: [BOB_UID],
      })
    );
    await adminDb.collection("share_permissions").doc(shareId).set(
      buildSharePermission(fileId, ALICE_UID, BOB_UID, {
        permissions: ["VIEW", "EDIT_METADATA"],
        status: "ACTIVE",
        expiresAt: futureTime(),
      })
    );
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertSucceeds(
    bobDb.collection("encrypted_files").doc(fileId).update({
      fileName: "thesis_reviewed_v2.pdf",
      description: "Peer review annotations updated",
      updatedAt: pastTime(500),
    })
  );
  // Editor cannot tamper with ownerId or ownerKeyEnvelope
  await assertFails(
    bobDb.collection("encrypted_files").doc(fileId).update({
      ownerKeyEnvelope: "TamperedEnvelope" + "Z".repeat(120),
      updatedAt: pastTime(400),
    })
  );
});

