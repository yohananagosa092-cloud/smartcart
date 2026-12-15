/**
 * משימה 37: בדיקות לפריטים חסרים. עשרה תרחישים על נתונים מדומים.
 *
 * מה נבדק: מה קורה כשפריט מהרשימה לא נמכר בכל הרשתות.
 * לפי האפיון (3.4), סכום הסל בכל רשת מחושב רק על "הסל המשותף": הפריטים שנמכרים בכל הרשתות הזמינות.
 * פריט שחסר ברשת אחת לפחות לא נכנס לסכום של אף רשת. הוא עובר לרשימה "פריטים חסרים" (missingItems),
 * ולידו הרשתות שבהן הוא כן נמצא (foundIn), כדי שמסכים 13 ו-14 יציגו אותו בנפרד.
 *
 * שלושה סוגי תרחישים, כמו שכתוב בתוכנית העבודה:
 * 1. פריט שחסר ברשת אחת (תרחישים 1–3).
 * 2. פריט שחסר בכמה רשתות (תרחישים 4–7).
 * 3. מוצר שהוסר מקובץ המחירים של הרשת (תרחישים 8–10), ומוצר שחזר אליו (תרחישים 11–12, נוספו).
 *
 * הבדיקות רצות על הפונקציות של הודיה בלי Firestore ובלי אמולטור:
 * - computeComparison (משימה 32): החישוב של compareBasket.
 * - diffPrices (משימה 25): ההשוואה בין קובץ המחירים החדש של רשת לבין הקליטה הקודמת.
 *
 * כל סכום צפוי חושב ביד באגורות, ורשום בהערה ליד הבדיקה.
 *
 * מילון קצר:
 * - describe: קבוצה של בדיקות עם כותרת משותפת.
 * - test: בדיקה אחת. אם אחד ה-expect בתוכה נכשל, הבדיקה נכשלת.
 * - expect(x).toBe(y): x שווה בדיוק ל-y (מספר, מחרוזת, true/false).
 * - expect(x).toEqual(y): x שווה ל-y שדה אחרי שדה (אובייקט או מערך).
 */

import {CatalogPrices, computeComparison} from "../src/compare/computeComparison";
import {diffPrices} from "../src/ingest/diffPrices";
import {ParsedItem} from "../src/ingest/parsePriceFull";
import {CHAIN_IDS, ChainId} from "../src/models";

/** מחיר ליחידה בשקלים בכל רשת. רשת שאין לה מפתח כאן = המוצר לא נמכר בה. */
type Prices = Partial<Record<ChainId, number>>;

/** חלב: נמכר בכל חמש הרשתות. */
const MILK: Prices = {ramiLevy: 6.9, shufersal: 7.2, yochananof: 7.1, chatziHinam: 6.95, osherAd: 7.0};

/** לחם: נמכר בכל חמש הרשתות. */
const BREAD: Prices = {ramiLevy: 8.5, shufersal: 9.9, yochananof: 9.4, chatziHinam: 8.9, osherAd: 8.7};

/** פסטה: חסרה רק באושר עד. */
const PASTA: Prices = {ramiLevy: 4.0, shufersal: 4.5, yochananof: 4.2, chatziHinam: 3.9};

/** גבינה: חסרה בשתי רשתות, שופרסל ואושר עד. */
const CHEESE: Prices = {ramiLevy: 5.0, yochananof: 5.5, chatziHinam: 4.9};

/** יין: נמכר רק ברמי לוי, וחסר בארבע הרשתות האחרות. */
const WINE: Prices = {ramiLevy: 30.0};

/** ברקוד לכל מוצר בבדיקה (מספרים מומצאים). */
const BARCODE = {milk: "100", bread: "200", pasta: "300", cheese: "400", wine: "500"};

/** קטלוג הבדיקה: ברקוד ← מחירים בכל רשת, בצורה שהפונקציה computeComparison מקבלת. */
const CATALOG: CatalogPrices = new Map([
  [BARCODE.milk, MILK],
  [BARCODE.bread, BREAD],
  [BARCODE.pasta, PASTA],
  [BARCODE.cheese, CHEESE],
  [BARCODE.wine, WINE],
]);

/** כל חמש הרשתות זמינות, כלומר לכולן יש מחירים. */
const ALL_CHAINS: ChainId[] = [...CHAIN_IDS];

/** פריטי הרשימה: ברקוד, שם וכמות, כמו שהם שמורים ברשימה של המשתמשת. */
const MILK_2 = {barcode: BARCODE.milk, name: "חלב", quantity: 2};
const BREAD_1 = {barcode: BARCODE.bread, name: "לחם", quantity: 1};
const PASTA_1 = {barcode: BARCODE.pasta, name: "פסטה", quantity: 1};
const CHEESE_3 = {barcode: BARCODE.cheese, name: "גבינה", quantity: 3};
const WINE_1 = {barcode: BARCODE.wine, name: "יין", quantity: 1};

/**
 * הסכום של הסל המשותף "חלב × 2 + לחם" בכל רשת. הרבה תרחישים מגיעים אליו,
 * כי הפריטים החסרים לא נספרים. החישוב באגורות:
 * רמי לוי 690×2 + 850 = 2230, שופרסל 720×2 + 990 = 2430, יוחננוף 710×2 + 940 = 2360,
 * חצי חינם 695×2 + 890 = 2280, אושר עד 700×2 + 870 = 2270.
 */
const MILK_BREAD_TOTALS = {ramiLevy: 22.3, shufersal: 24.3, yochananof: 23.6, chatziHinam: 22.8, osherAd: 22.7};

/** מחזיר מוצר מקובץ מחירים של רשת, כמו שהקליטה מפענחת אותו (רק הברקוד והמחיר חשובים כאן). */
const parsed = (barcode: string, price: number): ParsedItem =>
  ({barcode, name: "מוצר", brand: "", unitDescription: "", price});

describe("משימה 37: פריט שחסר ברשת אחת", () => {
  // תרחיש 1: הפסטה חסרה רק באושר עד. היא עוברת לפריטים החסרים,
  // ו-foundIn מראה את ארבע הרשתות שבהן היא כן נמכרת, לפי הסדר הקבוע של הרשתות
  test("הפריט עובר לפריטים החסרים, עם ארבע הרשתות שבהן הוא נמכר", () => {
    const r = computeComparison([MILK_2, BREAD_1, PASTA_1], CATALOG, ALL_CHAINS, null);
    expect(r.missingItems).toEqual([
      {barcode: BARCODE.pasta, name: "פסטה", quantity: 1, foundIn: ["ramiLevy", "shufersal", "yochananof", "chatziHinam"]},
    ]);
  });

  // תרחיש 2: בסל המשותף נשארים רק החלב והלחם, והסכום בכל רשת מחושב בלי הפסטה.
  // גם ברמי לוי, שבה הפסטה כן נמכרת: אחרת ההשוואה בין הרשתות לא הייתה הוגנת
  test("הסל המשותף והסכומים בכל הרשתות מחושבים בלי הפריט החסר", () => {
    const r = computeComparison([MILK_2, BREAD_1, PASTA_1], CATALOG, ALL_CHAINS, null);
    // 3 פריטים ברשימה, 2 בסל המשותף
    expect(r.commonItems).toBe(2);
    expect(r.totals).toEqual(MILK_BREAD_TOTALS);
    // בפירוט של רמי לוי אין שורה של פסטה
    expect(r.breakdown.ramiLevy?.items.map((line) => line.name)).toEqual(["חלב", "לחם"]);
  });

  // תרחיש 3: הפסטה חסרה רק באושר עד, אבל לאושר עד אין מחירים בכלל (הקליטה נכשלה, הרשת "לא זמינה").
  // אז משווים רק בין ארבע הרשתות הזמינות, ובכולן יש פסטה, ולכן היא כן נכנסת לסל המשותף.
  // באגורות: רמי לוי 2230+400 = 2630, שופרסל 2430+450 = 2880, יוחננוף 2360+420 = 2780, חצי חינם 2280+390 = 2670
  test("פריט שחסר רק ברשת לא זמינה נכנס לסל המשותף", () => {
    const available: ChainId[] = ["ramiLevy", "shufersal", "yochananof", "chatziHinam"];
    const r = computeComparison([MILK_2, BREAD_1, PASTA_1], CATALOG, available, null);
    expect(r.missingItems).toEqual([]);
    expect(r.commonItems).toBe(3);
    expect(r.unavailableChains).toEqual(["osherAd"]);
    expect(r.totals).toEqual({ramiLevy: 26.3, shufersal: 28.8, yochananof: 27.8, chatziHinam: 26.7});
  });
});

describe("משימה 37: פריט שחסר בכמה רשתות", () => {
  // תרחיש 4: הגבינה חסרה בשופרסל ובאושר עד. foundIn מראה רק את שלוש הרשתות שבהן היא נמכרת.
  // הכמות (3) נשמרת, כדי שהמסך יציג "גבינה × 3" ברשימת החסרים
  test("פריט שחסר בשתי רשתות: foundIn מכיל רק את שלוש הרשתות האחרות", () => {
    const r = computeComparison([MILK_2, BREAD_1, CHEESE_3], CATALOG, ALL_CHAINS, null);
    expect(r.missingItems).toEqual([
      {barcode: BARCODE.cheese, name: "גבינה", quantity: 3, foundIn: ["ramiLevy", "yochananof", "chatziHinam"]},
    ]);
    expect(r.totals).toEqual(MILK_BREAD_TOTALS);
  });

  // תרחיש 5: היין נמכר רק ברמי לוי. גם אם הוא היה מוריד את רמי לוי מהרשת הזולה,
  // הוא לא נספר, כי ארבע רשתות לא מוכרות אותו. הרשת הזולה נשארת רמי לוי עם 22.30 (חלב ולחם בלבד)
  test("פריט שנמכר רק ברשת אחת לא נספר בסכום של אף רשת, וגם לא של הרשת שמוכרת אותו", () => {
    const r = computeComparison([MILK_2, BREAD_1, WINE_1], CATALOG, ALL_CHAINS, null);
    expect(r.missingItems).toEqual([
      {barcode: BARCODE.wine, name: "יין", quantity: 1, foundIn: ["ramiLevy"]},
    ]);
    expect(r.totals.ramiLevy).toBe(22.3);
    expect(r.cheapestChain).toBe("ramiLevy");
  });

  // תרחיש 6: שלושה פריטים חסרים ברשימה אחת (פסטה, גבינה, יין). כל אחד מופיע פעם אחת,
  // לפי הסדר שלו ברשימה, עם הרשתות שלו. בסל המשותף נשארים רק החלב והלחם
  test("כמה פריטים חסרים יחד: כל אחד מופיע פעם אחת, לפי סדר הרשימה", () => {
    const r = computeComparison([PASTA_1, MILK_2, CHEESE_3, BREAD_1, WINE_1], CATALOG, ALL_CHAINS, null);
    expect(r.missingItems.map((missing) => missing.name)).toEqual(["פסטה", "גבינה", "יין"]);
    expect(r.commonItems).toBe(2);
    expect(r.totals).toEqual(MILK_BREAD_TOTALS);
  });

  // תרחיש 7: כל הפריטים ברשימה חסרים במשהו. הסל המשותף ריק: הסכום 0 בכל רשת,
  // ואין רשת זולה (null), כי אין על מה להשוות
  test("כשכל הפריטים חסרים, הסל המשותף ריק ואין רשת זולה", () => {
    const r = computeComparison([PASTA_1, CHEESE_3, WINE_1], CATALOG, ALL_CHAINS, null);
    expect(r.commonItems).toBe(0);
    expect(r.missingItems).toHaveLength(3);
    expect(r.totals).toEqual({ramiLevy: 0, shufersal: 0, yochananof: 0, chatziHinam: 0, osherAd: 0});
    expect(r.cheapestChain).toBeNull();
    expect(r.cheapestChains).toEqual([]);
  });
});

describe("משימה 37: מוצר שהוסר מקובץ המחירים של הרשת", () => {
  // תרחיש 8: בקליטה הקודמת לרשת היו חלב ופסטה. בקובץ החדש של הרשת יש רק חלב.
  // diffPrices מזהה שהפסטה הוסרה מהקובץ, והקליטה תמחק את המחיר שלה ברשת הזאת (writeChain.ts)
  test("diffPrices מזהה מוצר שהיה בקליטה הקודמת ולא מופיע בקובץ החדש", () => {
    const previous = new Map([[BARCODE.milk, 7.0], [BARCODE.pasta, 4.1]]);
    const diff = diffPrices([parsed(BARCODE.milk, 7.0)], previous);
    expect(diff.removed).toEqual([BARCODE.pasta]);
    // החלב לא השתנה, ולכן הוא לא "נוסף" ולא "שונה"
    expect(diff.added).toEqual([]);
    expect(diff.changed).toEqual([]);
    expect(diff.unchanged).toBe(1);
  });

  // תרחיש 9: לפני הקליטה הפסטה נמכרה בכל חמש הרשתות (באושר עד ב-4.10), ונכנסה לסל המשותף.
  // אחרי שאושר עד הוציאה אותה מהקובץ, הקליטה מחקה את המחיר שלה באושר עד,
  // ובהשוואה הבאה הפסטה עוברת לפריטים החסרים והסכומים חוזרים להיות של חלב ולחם בלבד.
  // לפני, באגורות: רמי לוי 2630, שופרסל 2880, יוחננוף 2780, חצי חינם 2670, אושר עד 2270+410 = 2680
  test("מוצר שהוסר מהקובץ של רשת אחת עובר מהסל המשותף לפריטים החסרים", () => {
    const before: CatalogPrices = new Map(CATALOG);
    before.set(BARCODE.pasta, {...PASTA, osherAd: 4.1});
    const r1 = computeComparison([MILK_2, BREAD_1, PASTA_1], before, ALL_CHAINS, null);
    expect(r1.commonItems).toBe(3);
    expect(r1.totals).toEqual({ramiLevy: 26.3, shufersal: 28.8, yochananof: 27.8, chatziHinam: 26.7, osherAd: 26.8});

    // אחרי הקליטה: כמו FieldValue.delete() על prices.osherAd ב-writeChain.ts
    const after: CatalogPrices = new Map(before);
    const pastaAfter = {...after.get(BARCODE.pasta)};
    delete pastaAfter.osherAd;
    after.set(BARCODE.pasta, pastaAfter);
    const r2 = computeComparison([MILK_2, BREAD_1, PASTA_1], after, ALL_CHAINS, null);
    expect(r2.commonItems).toBe(2);
    expect(r2.missingItems.map((missing) => missing.name)).toEqual(["פסטה"]);
    expect(r2.totals).toEqual(MILK_BREAD_TOTALS);
  });

  // תרחיש 10: מוצר שהוסר מהקבצים של כל הרשתות נמחק מהקטלוג לגמרי (writeChain.ts מוחק את המסמך).
  // אם הוא עדיין ברשימה של המשתמשת, הוא מופיע בפריטים החסרים עם foundIn ריק,
  // והחישוב לא נופל בגלל ברקוד שלא קיים בקטלוג
  test("מוצר שנמחק מהקטלוג מופיע בפריטים החסרים בלי אף רשת, והחישוב לא נכשל", () => {
    const gone = {barcode: "999", name: "חטיף שהוסר", quantity: 2};
    const r = computeComparison([MILK_2, BREAD_1, gone], CATALOG, ALL_CHAINS, null);
    expect(r.missingItems).toEqual([{barcode: "999", name: "חטיף שהוסר", quantity: 2, foundIn: []}]);
    expect(r.totals).toEqual(MILK_BREAD_TOTALS);
  });

  // תרחיש 11 (נוסף, הרעיון של יסכה): הכיוון ההפוך של תרחיש 9.
  // אושר עד החזירה את הפסטה לקובץ שלה, במחיר 4.10.
  // הקליטה מזהה אותה כמוצר שנוסף, וכותבת לה שוב מחיר.
  // בהשוואה הבאה הפסטה חוזרת לסל המשותף, ונספרת שוב בכל הרשתות.
  // באגורות, באושר עד: 2270 + 410 = 2680
  test("מוצר שחזר לקובץ של רשת חוזר מהפריטים החסרים לסל המשותף", () => {
    // הקליטה: אתמול היה באושר עד רק חלב, והיום יש גם פסטה
    const previous = new Map([[BARCODE.milk, 7.0]]);
    const diff = diffPrices([parsed(BARCODE.milk, 7.0), parsed(BARCODE.pasta, 4.1)], previous);
    expect(diff.added.map((item) => item.barcode)).toEqual([BARCODE.pasta]);

    // ההשוואה: לפני החזרה הפסטה חסרה (כמו בתרחיש 1)
    const r1 = computeComparison([MILK_2, BREAD_1, PASTA_1], CATALOG, ALL_CHAINS, null);
    expect(r1.missingItems.map((missing) => missing.name)).toEqual(["פסטה"]);

    // אחרי החזרה: לפסטה יש שוב מחיר באושר עד
    const back: CatalogPrices = new Map(CATALOG);
    back.set(BARCODE.pasta, {...PASTA, osherAd: 4.1});
    const r2 = computeComparison([MILK_2, BREAD_1, PASTA_1], back, ALL_CHAINS, null);
    expect(r2.missingItems).toEqual([]);
    expect(r2.commonItems).toBe(3);
    expect(r2.totals.osherAd).toBe(26.8);
  });

  // תרחיש 12 (נוסף, הרעיון של יסכה): הכיוון ההפוך של תרחיש 10.
  // החטיף נמחק מהקטלוג, כי אף רשת לא מכרה אותו.
  // עכשיו כל חמש הרשתות החזירו אותו לקובץ, במחיר 5.00.
  // הקליטה של כל רשת מזהה אותו כמוצר שנוסף, ויוצרת אותו מחדש בקטלוג.
  // החטיף נשאר ברשימה של המשתמשת כל הזמן, ולכן בהשוואה הבאה הוא חוזר לסל המשותף.
  // באגורות, ברמי לוי: 2230 + 500 × 2 = 3230
  test("מוצר שנמחק מהקטלוג וחזר לרשתות חוזר לסל המשותף", () => {
    const snack = {barcode: "999", name: "חטיף שחזר", quantity: 2};

    // הקליטה: לרשת לא היה החטיף בפעם הקודמת, ועכשיו הוא בקובץ
    const previous = new Map([[BARCODE.milk, 7.0]]);
    const diff = diffPrices([parsed(BARCODE.milk, 7.0), parsed("999", 5.0)], previous);
    expect(diff.added.map((item) => item.barcode)).toEqual(["999"]);

    // לפני: החטיף לא בקטלוג, ולכן הוא חסר בלי אף רשת (כמו בתרחיש 10)
    const r1 = computeComparison([MILK_2, BREAD_1, snack], CATALOG, ALL_CHAINS, null);
    expect(r1.missingItems).toEqual([{...snack, foundIn: []}]);

    // אחרי: החטיף חזר לקטלוג, עם מחיר בכל חמש הרשתות
    const back: CatalogPrices = new Map(CATALOG);
    back.set("999", {ramiLevy: 5.0, shufersal: 5.0, yochananof: 5.0, chatziHinam: 5.0, osherAd: 5.0});
    const r2 = computeComparison([MILK_2, BREAD_1, snack], back, ALL_CHAINS, null);
    expect(r2.missingItems).toEqual([]);
    expect(r2.commonItems).toBe(3);
    expect(r2.totals.ramiLevy).toBe(32.3);
  });
});
