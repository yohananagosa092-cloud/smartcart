/**
 * תרחישי הבדיקה של compareBasket, לפי docs/api-spec.md וסעיף 3.4 באפיון (משימה 30).
 *
 * מה זה compareBasket: פונקציית הענן שמחשבת כמה עולה רשימת הקניות בכל אחת מחמש הרשתות,
 * ומוצאת את הרשת הזולה. האפליקציה קוראת לה במסך 11 ("התחילי השוואה").
 *
 * מצב (משימה 32): compareBasket נכתבה, וכל התרחישים שהיו test.todo במשימה 30 הם עכשיו בדיקות אמיתיות
 * שמריצות את הפונקציה על נתוני fixtures.ts ומשוות את התוצאה ל-EXPECTED (משימות 34, 37, 46 ירחיבו אותן).
 *
 * מילון קצר:
 * - describe: קבוצה של בדיקות שקשורות זו לזו (כמו כותרת של פרק).
 * - test / test.todo: בדיקה אחת (או בדיקה ממתינה).
 * - HttpsError: הדרך שבה פונקציית ענן מחזירה שגיאה לאפליקציה. יש לה קוד כללי
 *   (למשל permission-denied) וסיבה מדויקת ב-details.reason (למשל NOT_MEMBER).
 */

import {getApps, initializeApp} from "firebase-admin/app";
import {Firestore, Timestamp, getFirestore} from "firebase-admin/firestore";
import {CompareError, runCompareBasket} from "../src/compare/compareBasket";
import {CatalogPrices, computeComparison} from "../src/compare/computeComparison";
import {CHAIN_IDS, ChainId} from "../src/models";
import {EXPECTED, PRODUCTS, TEST_LIST, TestItem} from "./fixtures";

// משימה 32: הפונקציה נכתבה, ולכן ה-test.todo של משימה 30 הפכו לבדיקות אמיתיות.
// קבוצות 1 ו-2 מריצות את הפונקציה כולה מול אמולטור של Firestore (הן מדולגות אם האמולטור לא רץ);
// קבוצה 3 בודקת את החישוב בלבד, בלי Firestore.
// הרצה עם האמולטור: firebase emulators:exec --only firestore --project demo-smartcart "npm test"

const EMULATOR = process.env.FIRESTORE_EMULATOR_HOST;
const describeEmulator = EMULATOR ? describe : describe.skip;
const PROJECT = "demo-smartcart";

let db: Firestore;

// הקריאה הראשונה לאמולטור איטית (חיבור והכנה), ולכן ברירת המחדל של 5 שניות קצרה מדי
jest.setTimeout(30_000);

/** מוחקת את כל הנתונים באמולטור, כדי שכל בדיקה תתחיל מאפס. */
async function clearDatabase(): Promise<void> {
  await fetch(`http://${EMULATOR}/emulator/v1/projects/${PROJECT}/databases/(default)/documents`, {method: "DELETE"});
}

interface SeedOptions {
  mode?: "LIST" | "BUDGET";
  budget?: unknown;
  items?: TestItem[];
  members?: string[];
  /** רשתות שהקליטה שלהן נכשלה (אין להן lastSuccessAt). */
  unavailable?: ChainId[];
}

/** כותבת באמולטור: קטלוג הבדיקה, חמש הרשתות, משתמשת, רשימה עם פריטים והשוואה בסטטוס PENDING. */
async function seed(options: SeedOptions = {}): Promise<void> {
  const unavailable = options.unavailable ?? [];
  const items = options.items ?? TEST_LIST;
  const batch = db.batch();
  for (const product of PRODUCTS) {
    batch.set(db.doc(`products/${product.barcode}`), {
      name: product.name,
      prices: Object.fromEntries(
        Object.entries(product.prices).map(([chain, price]) => [chain, {price, updatedAt: Timestamp.now()}])),
    });
  }
  for (const chain of CHAIN_IDS) {
    const failed = unavailable.includes(chain);
    batch.set(db.doc(`chains/${chain}`), {
      displayName: chain, lastSuccessAt: failed ? null : Timestamp.now(), lastStatus: failed ? "FAILED" : "SUCCESS",
    });
  }
  batch.set(db.doc("users/u1"), {email: "u1@t.com", displayName: "u1", comparisonCount: 0});
  batch.set(db.doc("shoppingLists/L1"), {
    name: "בדיקה", ownerUid: "u1", memberUids: options.members ?? ["u1"], itemCount: items.length,
    inviteToken: null, lastComparisonId: null, lastCheapestChain: null, lastCheapestTotal: null, lastBudget: null,
  });
  items.forEach((item, i) => batch.set(db.doc(`shoppingLists/L1/items/i${i}`), {...item, note: "", addedBy: "u1"}));
  batch.set(db.doc("comparisons/C1"), {
    listId: "L1", requestedBy: "u1", mode: options.mode ?? "LIST", budget: options.budget ?? null,
    status: "PENDING", step: 0, result: null, error: null, computeTimeMs: null, createdAt: Timestamp.now(),
  });
  await batch.commit();
}

/** קוראת ל-compareBasket כמו שהאפליקציה: המשתמשת u1, הרשימה L1 וההשוואה C1. */
const call = (uid: string | undefined = "u1", data: Record<string, unknown> = {listId: "L1", comparisonId: "C1"}) =>
  runCompareBasket(db, uid, data);

/** בודקת שהקריאה נכשלה עם הקוד (ועם הסיבה, אם צוינה). */
async function expectError(promise: Promise<unknown>, code: string, reason?: string): Promise<void> {
  await expect(promise).rejects.toBeInstanceOf(CompareError);
  await expect(promise).rejects.toMatchObject({code, ...(reason && {reason})});
}

const stored = async (path: string) => (await db.doc(path).get()).data() ?? {};

beforeAll(() => {
  if (!EMULATOR) return;
  if (getApps().length === 0) initializeApp({projectId: PROJECT});
  db = getFirestore();
});
beforeEach(async () => {
  if (EMULATOR) await clearDatabase();
});

/** קטלוג הבדיקה כמפה: ברקוד ← מחיר בכל רשת. */
const catalogOf = (products: {barcode: string; prices: Partial<Record<ChainId, number>>}[]): CatalogPrices =>
  new Map(products.map((p) => [p.barcode, p.prices]));
const CATALOG = catalogOf(PRODUCTS);
const ALL_CHAINS = [...CHAIN_IDS];

/**
 * קבוצה 1: הבדיקות שהפונקציה עושה לפני שהיא מתחילה לחשב.
 * לפי המפרט הן נעשות בסדר קבוע, ואם בדיקה נכשלת הפונקציה עוצרת ומחזירה שגיאה.
 * המטרה: שאף אחד לא יוכל להשוות רשימה שאינה שלו, ושלא יישמר חישוב על קלט שגוי.
 */
describeEmulator("compareBasket: checks before computing, in the spec's order", () => {
  // משתמשת שלא מחוברת לאפליקציה לא יכולה להפעיל את הפונקציה בכלל.
  // צפוי: שגיאה unauthenticated ("לא מזוהה").
  test("a call without a signed-in user is rejected with unauthenticated", async () => {
    await seed();
    // לא משתמשים ב-call: ברירת המחדל שלו היא u1, וכאן צריך קריאה בלי משתמשת בכלל
    await expectError(runCompareBasket(db, undefined, {listId: "L1", comparisonId: "C1"}), "unauthenticated");
  });

  // האפליקציה יוצרת קודם מסמך השוואה ב-comparisons ורק אז קוראת לפונקציה.
  // אם המסמך לא קיים (מזהה שגוי), אין מה לחשב. צפוי: invalid-argument ("קלט שגוי").
  test("a missing comparisons/{comparisonId} document is rejected with invalid-argument", async () => {
    await seed();
    await expectError(call("u1", {listId: "L1", comparisonId: "nope"}), "invalid-argument");
  });

  // משתמשת לא יכולה להפעיל השוואה שמשתמשת אחרת יצרה (השדה requestedBy הוא של מישהי אחרת).
  // צפוי: invalid-argument.
  test("a comparison requested by another user is rejected with invalid-argument", async () => {
    await seed();
    await expectError(call("u2"), "invalid-argument");
  });

  // מסמך ההשוואה שייך לרשימה אחת, והקריאה שלחה מזהה של רשימה אחרת: חוסר התאמה.
  // צפוי: invalid-argument.
  test("a comparison whose listId differs from the call's listId is rejected with invalid-argument", async () => {
    await seed();
    await db.doc("shoppingLists/L2").set({ownerUid: "u1", memberUids: ["u1"]});
    await expectError(call("u1", {listId: "L2", comparisonId: "C1"}), "invalid-argument");
  });

  // אפשר לחשב השוואה רק פעם אחת: רק כשהסטטוס שלה PENDING ("ממתינה").
  // השוואה שכבר הסתיימה (DONE) לא תחושב שוב. צפוי: invalid-argument.
  test("a comparison that is not PENDING (e.g. already DONE) is rejected with invalid-argument", async () => {
    await seed();
    await db.doc("comparisons/C1").update({status: "DONE"});
    await expectError(call(), "invalid-argument");
  });

  // רק מי שמשתתפת ברשימה (מופיעה ב-memberUids) יכולה להשוות אותה.
  // צפוי: permission-denied ("אין הרשאה") עם הסיבה NOT_MEMBER.
  test("a user who is not in memberUids gets permission-denied with reason NOT_MEMBER", async () => {
    await seed({members: ["u9"]});
    await expectError(call(), "permission-denied", "NOT_MEMBER");
  });

  // אין טעם להשוות רשימה ריקה. במסך 10 הכפתור מושבת, אבל השרת בודק שוב ליתר ביטחון.
  // צפוי: failed-precondition ("תנאי לא מתקיים") עם הסיבה LIST_EMPTY.
  test("a free-text row cannot start a comparison on its own", async () => {
    await seed({items: [{barcode: "", name: "Parsley", quantity: 1}]});
    await expectError(call(), "failed-precondition", "LIST_EMPTY");
  });

  test("free-text rows do not change the catalog totals", async () => {
    await seed({items: [...TEST_LIST, {barcode: "", name: "Parsley", quantity: 1}]});
    await call();
    expect(await stored("comparisons/C1")).toMatchObject({
      status: "DONE", result: {commonItems: EXPECTED.commonItems, totals: EXPECTED.totals},
    });
  });

  test("a list without items gets failed-precondition with reason LIST_EMPTY", async () => {
    await seed({items: []});
    await expectError(call(), "failed-precondition", "LIST_EMPTY");
    expect(await stored("comparisons/C1")).toMatchObject({status: "FAILED", error: "LIST_EMPTY"});
  });

  // בהשוואה לפי תקציב, התקציב חייב להיות מספר שלם בין 1 ל-10,000 ש"ח.
  // בודקים ערכים שגויים: 0 (קטן מדי), 10001 (גדול מדי), 12.5 (לא שלם), null (חסר).
  // צפוי: invalid-argument עם הסיבה INVALID_BUDGET.
  test("a BUDGET comparison with budget 0, 10001, 12.5 or null gets invalid-argument with reason INVALID_BUDGET", async () => {
    for (const budget of [0, 10001, 12.5, null]) {
      await clearDatabase();
      await seed({mode: "BUDGET", budget});
      await expectError(call(), "invalid-argument", "INVALID_BUDGET");
    }
  });

  // בדיקת הגבולות מהצד השני: 1 ו-10,000 הם הערכים הקיצוניים שעדיין מותרים, ולכן צריכים לעבור.
  test("a BUDGET comparison with budget 1 or 10000 is accepted", async () => {
    for (const budget of [1, 10000]) {
      await clearDatabase();
      await seed({mode: "BUDGET", budget});
      await expect(call()).resolves.toEqual({comparisonId: "C1", status: "DONE"});
    }
  });
});

/**
 * קבוצה 2: מה הפונקציה שומרת ב-Firestore כשהיא מצליחה (או נכשלת באמצע).
 * המסכים באפליקציה קוראים את הנתונים האלה, ולכן הם חייבים להיות שם ובשמות הנכונים.
 */
describeEmulator("compareBasket: what it writes", () => {
  // התשובה שחוזרת לאפליקציה מיד: המזהה של ההשוואה והסטטוס DONE ("הסתיימה").
  test("returns { comparisonId, status: DONE }", async () => {
    await seed();
    await expect(call()).resolves.toEqual({comparisonId: "C1", status: "DONE"});
  });

  // מסמך ההשוואה מתעדכן לסיום: status = DONE, step = 5 (השלב האחרון במסך 12),
  // result עם התוצאה, ו-computeTimeMs = כמה מילישניות לקח החישוב.
  test("the comparison ends with status DONE, step 5, a result and computeTimeMs", async () => {
    await seed({mode: "BUDGET", budget: EXPECTED.budget});
    await call();
    const comparison = await stored("comparisons/C1");
    expect(comparison).toMatchObject({status: "DONE", step: 5, error: null});
    expect(typeof comparison.computeTimeMs).toBe("number");
    expect(comparison.result).toMatchObject({
      commonItems: EXPECTED.commonItems, totals: EXPECTED.totals, cheapestChain: EXPECTED.cheapestChain,
    });
  });

  // גם הרשימה עצמה מתעדכנת בתוצאה האחרונה, כדי שמסך הבית (06) יציג "רמי לוי · 35.20 ₪".
  test("the list gets lastComparisonId, lastCheapestChain and lastCheapestTotal", async () => {
    await seed();
    await call();
    expect(await stored("shoppingLists/L1")).toMatchObject({
      lastComparisonId: "C1", lastCheapestChain: EXPECTED.cheapestChain, lastCheapestTotal: EXPECTED.totals.ramiLevy,
    });
  });

  // בהשוואה לפי תקציב נשמר גם התקציב ברשימה, כדי שבפעם הבאה מסך 11 יציע אותו שוב,
  // ושמסך 10 יציג כמה נשאר מהתקציב.
  test("a LIST comparison clears the previous budget", async () => {
    await seed();
    await db.doc("shoppingLists/L1").update({lastBudget: 250});
    await call();
    expect(await stored("shoppingLists/L1")).toMatchObject({lastBudget: null});
  });

  test("a BUDGET comparison saves lastBudget on the list", async () => {
    await seed({mode: "BUDGET", budget: EXPECTED.budget});
    await call();
    expect(await stored("shoppingLists/L1")).toMatchObject({lastBudget: EXPECTED.budget});
  });

  // מונה ההשוואות של המשתמשת גדל ב-1. הוא מוצג במסך הפרופיל (03).
  test("the user's comparisonCount grows by 1", async () => {
    await seed();
    await call();
    expect(await stored("users/u1")).toMatchObject({comparisonCount: 1});
  });

  // אם משהו נכשל באמצע החישוב (למשל תקלה בקריאת המחירים), ההשוואה לא נשארת "תקועה":
  // הסטטוס הופך ל-FAILED וקוד השגיאה נשמר בשדה error, כדי שהמסך יציג הודעה.
  test("an error during the computation leaves status FAILED with the reason in error", async () => {
    await seed();
    // db שזורק שגיאה כשקוראים את הקטלוג, כדי לדמות תקלה באמצע החישוב
    const broken = new Proxy(db, {
      get(target, prop) {
        if (prop === "getAll") return () => {throw new Error("boom");};
        const value = Reflect.get(target, prop, target);
        return typeof value === "function" ? value.bind(target) : value;
      },
    });
    await expectError(runCompareBasket(broken, "u1", {listId: "L1", comparisonId: "C1"}), "internal");
    expect(await stored("comparisons/C1")).toMatchObject({status: "FAILED", error: "INTERNAL"});
  });
});

/**
 * קבוצה 3: החישוב עצמו (אלגוריתם בסעיף 3.4 באפיון), על רשימת הבדיקה מ-fixtures.ts.
 * כאן משווים את מה שהפונקציה חישבה לתשובה שחושבה ביד (EXPECTED).
 */
describe("compareBasket: the computation (spec 3.4) on the test list in fixtures.ts", () => {
  // "הסל המשותף" = רק מוצרים שנמכרים בכל חמש הרשתות, כדי שההשוואה תהיה הוגנת.
  // ברשימת הבדיקה: חלב, לחם וביצים (3). החומוס לא, כי אין אותו באושר עד.
  test("commonItems counts only items found in all five chains (3)", async () => {
    const r = computeComparison(TEST_LIST, CATALOG, ALL_CHAINS, null);
    expect(r.commonItems).toBe(EXPECTED.commonItems);
  });

  // מוצר שחסר ברשת אחת לפחות לא נכנס לסכומים, אבל מוצג למשתמשת כ"חסר" (מסך 13),
  // יחד עם הרשתות שבהן כן מצאו אותו. ברשימת הבדיקה: החומוס, שנמצא בכל הרשתות חוץ מאושר עד.
  test("an item missing in one chain goes to missingItems with the chains it was found in (hummus)", async () => {
    const r = computeComparison(TEST_LIST, CATALOG, ALL_CHAINS, null);
    expect(r.missingItems.map((m) => m.barcode)).toEqual(EXPECTED.missingBarcodes);
    expect(r.missingItems[0].foundIn).toEqual(EXPECTED.missingFoundIn);
    expect(r.missingItems[0].quantity).toBe(3);
  });

  // הסכום בכל רשת = סכום של (מחיר × כמות) על כל הפריטים בסל המשותף.
  // התשובה הנכונה חושבה ביד ונמצאת ב-EXPECTED.totals (למשל רמי לוי 35.20 ₪).
  test("totals per chain match the hand calculation (EXPECTED.totals)", async () => {
    const r = computeComparison(TEST_LIST, CATALOG, ALL_CHAINS, null);
    expect(r.totals).toEqual(EXPECTED.totals);
  });

  // הרשת הזולה היא זו עם הסכום הנמוך ביותר. ברשימת הבדיקה: רמי לוי.
  test("cheapestChain is the chain with the lowest total (ramiLevy)", async () => {
    const r = computeComparison(TEST_LIST, CATALOG, ALL_CHAINS, null);
    expect(r.cheapestChain).toBe(EXPECTED.cheapestChain);
    expect(r.cheapestChains).toEqual([EXPECTED.cheapestChain]);
  });

  // מקרה קצה: שתי רשתות יוצאות בדיוק באותו סכום נמוך. לפי המפרט שתיהן נחשבות הזולות,
  // והפונקציה לא בוחרת אחת מהן באקראי.
  test("when two chains tie on the lowest total, both are cheapest", async () => {
    const tie = catalogOf([{
      barcode: "1", prices: {ramiLevy: 5, shufersal: 5, yochananof: 6, chatziHinam: 7, osherAd: 8},
    }]);
    const r = computeComparison([{barcode: "1", name: "x", quantity: 2}], tie, ALL_CHAINS, null);
    expect(r.cheapestChains).toEqual(["ramiLevy", "shufersal"]);
    expect(r.cheapestChain).toBe("ramiLevy");
  });

  // מקרה קצה: קליטת המחירים של רשת אחת נכשלה, ואין לה מחירים בכלל.
  // הרשת מסומנת "לא זמינה", ולא גורמת לכל המוצרים להיחשב "חסרים".
  test("a chain without any prices (failed ingestion) is unavailable and not in the common basket", async () => {
    // אושר עד לא זמינה (הקליטה נכשלה). החומוס חסר רק בה, ולכן בלעדיה הוא נכנס לסל המשותף
    const four = ALL_CHAINS.filter((c) => c !== "osherAd");
    const r = computeComparison(TEST_LIST, CATALOG, four, null);
    expect(r.unavailableChains).toEqual(["osherAd"]);
    expect(Object.keys(r.totals)).toEqual(four);
    // החומוס נמצא בכל ארבע הרשתות הזמינות, ולכן הוא בסל המשותף ולא "חסר"
    expect(r.commonItems).toBe(4);
    expect(r.missingItems).toEqual([]);
  });

  // בהשוואה לפי תקציב: כמה נשאר בכל רשת = התקציב פחות הסכום. מספר שלילי = חריגה מהתקציב.
  // ברשימת הבדיקה, עם תקציב של 36 ₪: ברמי לוי נשארים 0.80 ₪, ובשופרסל יש חריגה של 1.80 ₪.
  test("BUDGET: budgetLeft is budget minus the total in each chain, negative when over (EXPECTED.budgetLeft)", async () => {
    const r = computeComparison(TEST_LIST, CATALOG, ALL_CHAINS, EXPECTED.budget);
    expect(r.budgetLeft).toEqual(EXPECTED.budgetLeft);
  });

  // בהשוואה לפי רשימה אין תקציב, ולכן השדות budget ו-budgetLeft ריקים (null).
  test("LIST: budget and budgetLeft are null", async () => {
    const r = computeComparison(TEST_LIST, CATALOG, ALL_CHAINS, null);
    expect(r.budgetLeft).toBeNull();
  });

  // מחשב שמחשב בשקלים עם נקודה עשרונית יכול לטעות בעיגול (למשל 0.1 + 0.2 = 0.30000000000000004).
  // לכן המפרט דורש לחשב באגורות (מספרים שלמים) ולהציג בשקלים עם שתי ספרות אחרי הנקודה.
  test("amounts are rounded to two decimals, computed in agorot", async () => {
    // 6.9 × 3 במחשב הוא 20.700000000000003, ו-0.1 + 0.2 הוא 0.30000000000000004
    const small = catalogOf([
      {barcode: "1", prices: {ramiLevy: 6.9, shufersal: 6.9, yochananof: 6.9, chatziHinam: 6.9, osherAd: 6.9}},
      {barcode: "2", prices: {ramiLevy: 0.1, shufersal: 0.1, yochananof: 0.1, chatziHinam: 0.1, osherAd: 0.1}},
      {barcode: "3", prices: {ramiLevy: 0.2, shufersal: 0.2, yochananof: 0.2, chatziHinam: 0.2, osherAd: 0.2}},
    ]);
    const a = computeComparison([{barcode: "1", name: "a", quantity: 3}], small, ALL_CHAINS, null);
    expect(a.totals.ramiLevy).toBe(20.7);
    const b = computeComparison(
      [{barcode: "2", name: "b", quantity: 1}, {barcode: "3", name: "c", quantity: 1}], small, ALL_CHAINS, null);
    expect(b.totals.ramiLevy).toBe(0.3);
  });
  // מקרה קצה: אין אף פריט בסל המשותף (הכול חסר). אין רשת זולה, אבל גם אין קריסה.
  test("an empty common basket has no cheapest chain and zero totals", async () => {
    const r = computeComparison([{barcode: "999", name: "לא קיים", quantity: 1}], CATALOG, ALL_CHAINS, null);
    expect(r.commonItems).toBe(0);
    expect(r.cheapestChain).toBeNull();
    expect(r.cheapestChains).toEqual([]);
    expect(r.totals.ramiLevy).toBe(0);
    expect(r.missingItems[0].foundIn).toEqual([]);
  });

  // הפירוט (מסך 14): לכל רשת יש שורה לכל פריט בסל המשותף, והסכום שלהן שווה לסכום הרשת.
  test("the breakdown lists the common items and sums to the chain total", async () => {
    const r = computeComparison(TEST_LIST, CATALOG, ALL_CHAINS, null);
    expect(r.breakdown.ramiLevy?.items.map((i) => i.barcode)).toEqual(["7290000000017", "7290000000024", "7290000000031"]);
    expect(r.breakdown.ramiLevy?.items[0]).toEqual({
      barcode: "7290000000017", name: "חלב 3%", quantity: 2, unitPrice: 6.9, cost: 13.8,
    });
    expect(r.breakdown.ramiLevy?.total).toBe(EXPECTED.totals.ramiLevy);
  });
});
