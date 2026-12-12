const {
  initializeTestEnvironment,
  assertSucceeds,
  assertFails,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

const PROJECT_ID = "finsight-rules-test";
const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

let testEnv;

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
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

function nowPast() {
  return new Date(Date.now() - 2000);
}

test("Unauthenticated user cannot read or write private holdings or community posts", async () => {
  const anonDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(anonDb.collection("users").doc("alice").collection("holdings").doc("rel_nse").get());
  await assertFails(anonDb.collection("communityPosts").get());
});

test("Strict per-user isolation on holdings, decisions, and input bounds", async () => {
  const aliceDb = testEnv.authenticatedContext("alice").firestore();
  const bobDb = testEnv.authenticatedContext("bob").firestore();
  const ts = nowPast();

  const holdingPayload = {
    market: "NSE",
    symbol: "RELIANCE",
    name: "Reliance Industries",
    sector: "Energy & Telecom",
    quantity: 20,
    averagePrice: 1000,
    markPrice: 1000,
    asOf: "2026-12-06",
    targetWeight: 15,
    createdAt: ts,
    updatedAt: ts,
  };

  await assertSucceeds(
    aliceDb.collection("users").doc("alice").collection("holdings").doc("rel_nse").set(holdingPayload)
  );
  await assertSucceeds(
    aliceDb.collection("users").doc("alice").collection("holdings").doc("rel_nse").get()
  );

  // Cross-user read, write, delete must fail
  await assertFails(
    bobDb.collection("users").doc("alice").collection("holdings").doc("rel_nse").get()
  );
  await assertFails(
    bobDb.collection("users").doc("alice").collection("holdings").doc("hack").set(holdingPayload)
  );
  await assertFails(
    bobDb.collection("users").doc("alice").collection("holdings").doc("rel_nse").delete()
  );

  // Invalid holding quantity <= 0 and future timestamp must fail
  await assertFails(
    aliceDb.collection("users").doc("alice").collection("holdings").doc("bad_qty").set({
      ...holdingPayload,
      quantity: 0,
    })
  );
  await assertFails(
    aliceDb.collection("users").doc("alice").collection("holdings").doc("future_ts").set({
      ...holdingPayload,
      createdAt: new Date(Date.now() + 60000),
    })
  );
});

test("Blocks direct wallet tampering and enforces atomic immutable ledger-backed mutations", async () => {
  const aliceDb = testEnv.authenticatedContext("alice").firestore();
  const bobDb = testEnv.authenticatedContext("bob").firestore();
  const stateRef = aliceDb.collection("users").doc("alice").collection("paperAccount").doc("state");
  const ts = nowPast();

  // Cannot create account with arbitrary inflated cash
  await assertFails(
    stateRef.set({
      cashPaise: 99999999,
      contributedPaise: 10000000,
      realizedPaise: 0,
      day: 12,
      lastLedgerRef: "init",
      updatedAt: ts,
    })
  );

  // Valid initial paper account creation (₹1,00,000)
  await assertSucceeds(
    stateRef.set({
      cashPaise: 10000000,
      contributedPaise: 10000000,
      realizedPaise: 0,
      day: 12,
      lastLedgerRef: "init",
      updatedAt: ts,
    })
  );

  // Direct tampering with cashPaise without matching immutable ledger doc MUST fail
  await assertFails(
    stateRef.update({
      cashPaise: 50000000,
      updatedAt: nowPast(),
    })
  );

  // Atomic deposit backed by newly created walletFlows/{ref} MUST succeed
  const flowRef = aliceDb.collection("users").doc("alice").collection("walletFlows").doc("dep_token_001");
  const depBatch = aliceDb.batch();
  depBatch.set(flowRef, {
    reference: "dep_token_001",
    amountPaise: 500000,
    kind: "deposit",
    balanceAfterPaise: 10500000,
    createdAt: nowPast(),
  });
  depBatch.update(stateRef, {
    cashPaise: 10500000,
    contributedPaise: 10500000,
    lastLedgerRef: "dep_token_001",
    updatedAt: nowPast(),
  });
  await assertSucceeds(depBatch.commit());

  // Replaying same deposit reference MUST fail (immutable create-only ledger)
  const replayBatch = aliceDb.batch();
  replayBatch.set(flowRef, {
    reference: "dep_token_001",
    amountPaise: 500000,
    kind: "deposit",
    balanceAfterPaise: 11000000,
    createdAt: nowPast(),
  });
  replayBatch.update(stateRef, {
    cashPaise: 11000000,
    contributedPaise: 11000000,
    lastLedgerRef: "dep_token_001",
    updatedAt: nowPast(),
  });
  await assertFails(replayBatch.commit());

  // Updating or deleting existing walletFlow MUST fail
  await assertFails(flowRef.delete());
  await assertFails(flowRef.update({ amountPaise: 999999 }));

  // Advancing replay day only (no balance change) MUST succeed
  await assertSucceeds(stateRef.update({ day: 13, updatedAt: nowPast() }));

  // Atomic paper BUY trade backed by newly created paperTrades/{token} MUST succeed
  const tradeRef = aliceDb.collection("users").doc("alice").collection("paperTrades").doc("ord_001");
  const tradeBatch = aliceDb.batch();
  tradeBatch.set(tradeRef, {
    token: "ord_001",
    day: 13,
    symbol: "RELIANCE",
    side: "BUY",
    qty: 2,
    pricePaise: 131000,
    cashAfterPaise: 10238000,
    realizedPaise: 0,
    createdAt: nowPast(),
  });
  tradeBatch.update(stateRef, {
    cashPaise: 10238000,
    lastLedgerRef: "ord_001",
    updatedAt: nowPast(),
  });
  await assertSucceeds(tradeBatch.commit());

  // Cross-user read of paper account & trades MUST fail
  await assertFails(bobDb.collection("users").doc("alice").collection("paperAccount").doc("state").get());
  await assertFails(bobDb.collection("users").doc("alice").collection("paperTrades").doc("ord_001").get());
});

test("Community authorship, bounded votes/reports, and Kotlin-aligned room query", async () => {
  const aliceDb = testEnv.authenticatedContext("alice").firestore();
  const bobDb = testEnv.authenticatedContext("bob").firestore();
  const postRef = aliceDb.collection("communityPosts").doc("post_001");
  const ts = nowPast();

  await assertSucceeds(
    postRef.set({
      room: "sip",
      authorId: "alice",
      authorName: "Alice Investor",
      title: "5-Year HDFC SIP Review",
      body: "Comparing Flexi Cap and Mid Cap overlap before increasing monthly SIP.",
      voteCount: 0,
      replyCount: 0,
      reported: false,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Kotlin-aligned room query succeeds
  await assertSucceeds(
    bobDb.collection("communityPosts").where("room", "==", "sip").orderBy("createdAt", "desc").get()
  );

  // Bob cannot edit Alice's title/body or delete her post
  const bobPostRef = bobDb.collection("communityPosts").doc("post_001");
  await assertFails(bobPostRef.update({ title: "Hijacked", updatedAt: nowPast() }));
  await assertFails(bobPostRef.delete());

  // Bob can upvote (+1) but cannot jump voteCount by +5
  await assertSucceeds(bobPostRef.update({ voteCount: 1, updatedAt: nowPast() }));
  await assertFails(bobPostRef.update({ voteCount: 6, updatedAt: nowPast() }));

  // Bob can report post
  await assertSucceeds(bobPostRef.update({ reported: true, updatedAt: nowPast() }));
  await assertSucceeds(
    bobDb.collection("communityReports").doc("rep_001").set({
      postId: "post_001",
      reporterId: "bob",
      reason: "Off-topic promotional content",
      createdAt: nowPast(),
    })
  );
});
