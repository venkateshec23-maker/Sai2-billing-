const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const SHOP_ID = "shree_sai_sirsi";
const OWNER1_UID = "uid_owner_1";
const OWNER1_EMAIL = "venkateshgayakwad47@gmail.com";
const OWNER2_UID = "uid_owner_2";
const OWNER2_EMAIL = "owner2@example.com";
const OUTSIDER_UID = "uid_outsider";
const OUTSIDER_EMAIL = "stranger@example.com";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

let testEnv;

function pastDate(msAgo = 5000) {
  return new Date(Date.now() - msAgo);
}

function owner1Db() {
  return testEnv
    .authenticatedContext(OWNER1_UID, { email: OWNER1_EMAIL, email_verified: true })
    .firestore();
}

function owner2Db() {
  return testEnv
    .authenticatedContext(OWNER2_UID, { email: OWNER2_EMAIL, email_verified: true })
    .firestore();
}

function outsiderDb() {
  return testEnv
    .authenticatedContext(OUTSIDER_UID, { email: OUTSIDER_EMAIL, email_verified: true })
    .firestore();
}

function unverifiedOwner1Db() {
  return testEnv
    .authenticatedContext(OWNER1_UID, { email: OWNER1_EMAIL, email_verified: false })
    .firestore();
}

async function seedShop(memberEmails = [OWNER1_EMAIL]) {
  const ts = pastDate(10000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("shops").doc(SHOP_ID).set({
      nameEn: "Shree Sai Steels and Gifts",
      nameKn: "ಶ್ರೀ ಸಾಯಿ ಸ್ಟೀಲ್ಸ್ ಅಂಡ್ ಗಿಫ್ಟ್ಸ್",
      addressEn: "C.P. Bazar, Barkur Chowk, Sirsi, Karnataka 581401",
      phone1: "9980018763",
      phone2: "9591983924",
      gstin: "29BHRPG6281N1ZF",
      gstMode: "COMPOSITION",
      upiVerified: false,
      memberEmails,
      ownerNames: memberEmails.map((_, i) => `Owner ${i + 1}`),
      updatedByUid: OWNER1_UID,
      updatedByName: "Owner 1",
      createdAt: ts,
      updatedAt: ts,
    });
  });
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
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

test("Unauthenticated, outsider, and unverified email are denied", async () => {
  await seedShop([OWNER1_EMAIL]);
  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection("shops").doc(SHOP_ID).get());
  await assertFails(outsiderDb().collection("shops").doc(SHOP_ID).get());
  await assertFails(unverifiedOwner1Db().collection("shops").doc(SHOP_ID).get());
  await assertFails(
    outsiderDb().collection("shops").doc(SHOP_ID).collection("categories").doc("c1").get()
  );
  await assertFails(unauth.collection("anything").doc("x").set({ a: 1 }));
});

test("Owner 1 can bootstrap shop and add Owner 2 (max 3), outsider cannot bootstrap", async () => {
  const ts = pastDate();
  const payload = {
    nameEn: "Shree Sai Steels and Gifts",
    nameKn: "ಶ್ರೀ ಸಾಯಿ ಸ್ಟೀಲ್ಸ್ ಅಂಡ್ ಗಿಫ್ಟ್ಸ್",
    addressEn: "C.P. Bazar, Barkur Chowk, Sirsi, Karnataka 581401",
    phone1: "9980018763",
    gstin: "29BHRPG6281N1ZF",
    gstMode: "COMPOSITION",
    memberEmails: [OWNER1_EMAIL],
    updatedByUid: OWNER1_UID,
    createdAt: ts,
    updatedAt: ts,
  };
  await assertFails(
    outsiderDb().collection("shops").doc(SHOP_ID).set({
      ...payload,
      memberEmails: [OUTSIDER_EMAIL],
      updatedByUid: OUTSIDER_UID,
    })
  );
  await assertSucceeds(owner1Db().collection("shops").doc(SHOP_ID).get());
  await assertSucceeds(owner1Db().collection("shops").doc(SHOP_ID).set(payload));
  await assertSucceeds(
    owner1Db().collection("shops").doc(SHOP_ID).update({
      memberEmails: [OWNER1_EMAIL, OWNER2_EMAIL],
      updatedByUid: OWNER1_UID,
      updatedAt: pastDate(1000),
    })
  );
  await assertSucceeds(owner2Db().collection("shops").doc(SHOP_ID).get());
  // Cannot add 4 owners
  await assertFails(
    owner1Db().collection("shops").doc(SHOP_ID).update({
      memberEmails: [OWNER1_EMAIL, OWNER2_EMAIL, "o3@example.com", "o4@example.com"],
      updatedByUid: OWNER1_UID,
      updatedAt: pastDate(500),
    })
  );
  // Cannot delete shop
  await assertFails(owner1Db().collection("shops").doc(SHOP_ID).delete());
});

test("Filtered memberEmails list succeeds; unfiltered fails; non-existent get works for owner", async () => {
  await seedShop([OWNER1_EMAIL, OWNER2_EMAIL]);
  const db1 = owner1Db();
  const catRef = db1.collection("shops").doc(SHOP_ID).collection("categories").doc("cat-1");
  // Idempotent existence check before create
  await assertSucceeds(catRef.get());
  await assertSucceeds(
    catRef.set({
      name: "Steel Utensils",
      sortOrder: 0,
      active: true,
      memberEmails: [OWNER1_EMAIL, OWNER2_EMAIL],
      createdByUid: OWNER1_UID,
      createdAt: pastDate(),
      updatedAt: pastDate(),
    })
  );
  await assertSucceeds(
    db1
      .collection("shops")
      .doc(SHOP_ID)
      .collection("categories")
      .where("memberEmails", "array-contains", OWNER1_EMAIL)
      .get()
  );
  await assertFails(db1.collection("shops").doc(SHOP_ID).collection("categories").get());
  // Reject unexpected @DocumentId "id" key and future timestamp
  await assertFails(
    db1.collection("shops").doc(SHOP_ID).collection("categories").doc("cat-bad").set({
      id: "cat-bad",
      name: "Bad",
      sortOrder: 0,
      active: true,
      memberEmails: [OWNER1_EMAIL],
      createdByUid: OWNER1_UID,
      createdAt: pastDate(),
      updatedAt: pastDate(),
    })
  );
  await assertFails(
    db1.collection("shops").doc(SHOP_ID).collection("categories").doc("cat-future").set({
      name: "Future",
      sortOrder: 0,
      active: true,
      memberEmails: [OWNER1_EMAIL],
      createdByUid: OWNER1_UID,
      createdAt: new Date(Date.now() + 120000),
      updatedAt: pastDate(),
    })
  );
});

test("UPI payment requires confirmation and UTR >= 3; payments are append-only", async () => {
  await seedShop([OWNER1_EMAIL, OWNER2_EMAIL]);
  const db1 = owner1Db();
  const payCol = db1.collection("shops").doc(SHOP_ID).collection("payments");
  const base = {
    invoiceId: "inv-1",
    method: "UPI",
    amountPaise: 50000,
    upiConfirmed: true,
    upiRef: "UTR123456",
    paidAtMillis: Date.now() - 5000,
    deviceId: "D1",
    recordedByUid: OWNER1_UID,
    recordedByName: "Owner 1",
    memberEmails: [OWNER1_EMAIL],
    createdAt: pastDate(),
    updatedAt: pastDate(),
  };
  await assertFails(payCol.doc("p-unconf").set({ ...base, upiConfirmed: false }));
  await assertFails(payCol.doc("p-short").set({ ...base, upiRef: "12" }));
  await assertSucceeds(payCol.doc("p-ok").set(base));
  // Cannot edit amount or delete
  await assertFails(payCol.doc("p-ok").update({ amountPaise: 100, updatedAt: pastDate(500) }));
  await assertFails(payCol.doc("p-ok").delete());
  // MemberEmails refresh only IS allowed
  await assertSucceeds(
    payCol.doc("p-ok").update({
      memberEmails: [OWNER1_EMAIL, OWNER2_EMAIL],
      updatedAt: pastDate(500),
    })
  );
  // Negative REVERSAL payment allowed
  await assertSucceeds(
    payCol.doc("p-rev").set({
      ...base,
      method: "REVERSAL",
      amountPaise: -50000,
      upiConfirmed: false,
      upiRef: "Cancel inv-1",
    })
  );
});

test("Invoice create ACTIVE, cancel-only update, no delete; stock review allowed on SALE", async () => {
  await seedShop([OWNER1_EMAIL]);
  const db1 = owner1Db();
  const invRef = db1.collection("shops").doc(SHOP_ID).collection("invoices").doc("inv-100");
  const inv = {
    invoiceNumber: "D1/26-27/0001",
    deviceId: "D1",
    financialYear: "26-27",
    seqNumber: 1,
    billType: "NORMAL",
    interState: false,
    taxInclusive: false,
    customerName: "Walk-in",
    priceList: "RETAIL",
    subtotalPaise: 10000,
    itemDiscountPaise: 0,
    billDiscountPaise: 0,
    billDiscountType: "NONE",
    billDiscountValue: 0,
    taxablePaise: 10000,
    cgstPaise: 0,
    sgstPaise: 0,
    igstPaise: 0,
    roundOffPaise: 0,
    grandTotalPaise: 10000,
    status: "ACTIVE",
    issuedAtMillis: Date.now() - 5000,
    createdByUid: OWNER1_UID,
    createdByName: "Owner 1",
    memberEmails: [OWNER1_EMAIL],
    createdAt: pastDate(),
    updatedAt: pastDate(),
  };
  await assertFails(invRef.set({ ...inv, status: "CANCELLED" }));
  await assertSucceeds(invRef.set(inv));
  await assertFails(invRef.update({ grandTotalPaise: 1, updatedAt: pastDate(500) }));
  await assertSucceeds(
    invRef.update({
      status: "CANCELLED",
      cancelReason: "Customer returned",
      cancelledByUid: OWNER1_UID,
      cancelledByName: "Owner 1",
      cancelledAtMillis: Date.now() - 1000,
      updatedAt: pastDate(500),
    })
  );
  await assertFails(invRef.delete());

  // Stock movement create (initially flaggedNegative: false) + concurrent negative-stock review update
  const movRef = db1.collection("shops").doc(SHOP_ID).collection("stock_movements").doc("mov-1");
  await assertSucceeds(
    movRef.set({
      varietyId: "var-1",
      invoiceId: "inv-100",
      movementType: "SALE",
      deltaMilli: -2000,
      flaggedNegative: false,
      reviewed: false,
      deviceId: "D1",
      movedAtMillis: Date.now() - 4000,
      createdByUid: OWNER1_UID,
      createdByName: "Owner 1",
      memberEmails: [OWNER1_EMAIL],
      createdAt: pastDate(),
      updatedAt: pastDate(),
    })
  );
  await assertFails(movRef.update({ deltaMilli: 0, updatedAt: pastDate(500) }));
  await assertSucceeds(
    movRef.update({
      flaggedNegative: true,
      reviewed: true,
      reviewedByUid: OWNER1_UID,
      reviewedByName: "Owner 1",
      reviewedAtMillis: Date.now() - 500,
      reviewNote: "Verified physical stock",
      updatedAt: pastDate(500),
    })
  );
  await assertFails(movRef.delete());
});
