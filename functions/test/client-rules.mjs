import assert from "node:assert/strict";

// Run through firebase emulators:exec --only auth,firestore --project demo-smartcart.
function localhost(key) {
  const address = process.env[key];
  assert.match(address ?? "", /^(127\.0\.0\.1|localhost):\d+$/);
  return "http://" + address;
}
const auth = localhost("FIREBASE_AUTH_EMULATOR_HOST");
const db = localhost("FIRESTORE_EMULATOR_HOST") +
  "/v1/projects/demo-smartcart/databases/(default)/documents/";
async function signUp() {
  const res = await fetch(auth + "/identitytoolkit.googleapis.com/v1/accounts:signUp?key=demo", {
    method: "POST", headers: {"Content-Type": "application/json"},
    body: JSON.stringify({returnSecureToken: true}),
  });
  assert.equal(res.status, 200);
  return res.json();
}
const owner = await signUp();
const other = await signUp();
const string = stringValue => ({stringValue});
const int = integerValue => ({integerValue});
async function check(account, path, fields, expected) {
  const res = await fetch(db + path, {
    method: fields ? "PATCH" : "GET",
    headers: {"Content-Type": "application/json", Authorization: "Bearer " + account.idToken},
    body: fields ? JSON.stringify({fields}) : undefined,
  });
  assert.equal(res.status, expected, path + " " + (await res.text()).slice(0, 240));
  console.log("PASS", path, expected);
}
const uid = string(owner.localId);
const list = "shoppingLists/" + crypto.randomUUID();
const data = {name: string("Test"), ownerUid: uid, memberUids: {arrayValue: {values: [uid]}}};
await check(owner, list, data, 200);
await check(owner, list, null, 200);
await check(other, list, null, 403);
await check(owner, list, {...data, lastBudget: int(250)}, 403);
const item = {name: string("Parsley"), barcode: string("729000"), quantity: int(1), addedBy: uid};
await check(owner, list + "/items/free", item, 200);
// כל פריט חייב להיות מוצר מהקטלוג, עם ברקוד של ספרות בלבד.
await check(owner, list + "/items/nobarcode", {...item, barcode: string("")}, 403);
await check(owner, list + "/items/catalog", {...item, barcode: string("729123")}, 200);
await check(other, list + "/items/free", null, 403);
const comparison = {listId: string(list.split("/")[1]), requestedBy: uid, status: string("PENDING"),
  mode: string("BUDGET"), budget: int(250), step: int(0)};
const id = "comparisons/" + crypto.randomUUID();
await check(owner, id, comparison, 200);
await check(other, id, null, 403);
await check(owner, id, {...comparison, step: int(5)}, 403);
await check(owner, id + "bad", {...comparison, budget: int(10001)}, 403);

// Seed membership only in the local emulator. All assertions use client ID tokens.
const {initializeApp} = await import("firebase-admin/app");
const {getFirestore} = await import("firebase-admin/firestore");
const admin = getFirestore(initializeApp({projectId: "demo-smartcart"}));
await admin.doc(list).update({memberUids: [owner.localId, other.localId]});
const member = admin.doc(list + "/members/" + other.localId);
await member.set({role: "VIEWER"});
await check(other, list + "/items/free", null, 200);
const newItem = {...item, addedBy: string(other.localId)};
await check(other, list + "/items/second", newItem, 403);
await member.update({role: "EDITOR"});
await check(other, list + "/items/second", newItem, 200);
await check(other, list, {...data, name: string("unauthorized")}, 403);
await admin.terminate();
