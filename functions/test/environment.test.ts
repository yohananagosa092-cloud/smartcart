/**
 * בדיקה שסביבת הבדיקות עובדת (משימה 30), ושהתוצאה הצפויה ב-fixtures.ts נכונה.
 * כך, כשהבדיקות של compareBasket ייכשלו, נדע שהבעיה בפונקציה ולא בנתוני הבדיקה.
 *
 * מילון קצר:
 * - describe: קבוצה של בדיקות שקשורות זו לזו.
 * - test: בדיקה אחת. אם כל ה-expect בתוכה מתקיימים, היא עוברת.
 * - expect(x).toBe(y): "אני מצפה ש-x יהיה שווה ל-y". אם לא, הבדיקה נכשלת ומראה את שני הערכים.
 */
import {CHAIN_IDS, LIMITS} from "../src/models";
import {EXPECTED, PRODUCTS, TEST_LIST} from "./fixtures";

/**
 * ממירה שקלים לאגורות: 6.90 ← 690.
 * החישוב באגורות (מספרים שלמים) מונע שגיאות עיגול, כמו שכתוב במפרט.
 * Math.round מעגל, כי 6.90 × 100 יוצא במחשב 690.0000000000001.
 */
const toAgorot = (shekels: number) => Math.round(shekels * 100);

/**
 * מוצאת מוצר בקטלוג הבדיקה לפי הברקוד שלו.
 * אם הברקוד לא קיים, זורקת שגיאה, כדי שטעות בנתוני הבדיקה תתגלה מיד.
 */
const productOf = (barcode: string) => {
  const product = PRODUCTS.find((p) => p.barcode === barcode);
  if (!product) throw new Error(`no product ${barcode} in fixtures`);
  return product;
};

/** קבוצה 1: הסביבה עצמה עובדת. */
describe("test environment", () => {
  // אם הבדיקה הזו עוברת, סימן ש-Jest מצליח להריץ TypeScript
  // ולייבא קוד מהשרת (src/models.ts של הודיה).
  test("Jest runs TypeScript and can import the server models", () => {
    // יש בדיוק 5 רשתות במודל: רמי לוי, שופרסל, יוחננוף, חצי חינם ואושר עד
    expect(CHAIN_IDS).toHaveLength(5);
    // התקציב המקסימלי במודל הוא 10,000 ש"ח, כמו באפיון
    expect(LIMITS.budgetMax).toBe(10000);
  });
});

/** קבוצה 2: נתוני הבדיקה (fixtures.ts) תקינים, והחישוב הידני שבהם נכון. */
describe("test list fixture", () => {
  /** האם המוצר נמכר בכל חמש הרשתות (ולכן נכנס ל"סל המשותף"). */
  const isCommon = (barcode: string) =>
    CHAIN_IDS.every((chain) => productOf(barcode).prices[chain] !== undefined);

  // כל פריט ברשימת הבדיקה חייב להופיע בקטלוג, אחרת אין לו מחירים ואין מה לחשב.
  test("every item in the list is in the product catalog", () => {
    for (const item of TEST_LIST) expect(() => productOf(item.barcode)).not.toThrow();
  });

  // בודקת את החלוקה לסל משותף ולפריטים חסרים: 3 פריטים בסל, והחומוס חסר.
  test("the common basket and the missing items match the expected result", () => {
    // מחלקים את הרשימה לשתיים: מה שנמכר בכל הרשתות, ומה שחסר לפחות באחת
    const common = TEST_LIST.filter((item) => isCommon(item.barcode));
    const missing = TEST_LIST.filter((item) => !isCommon(item.barcode));

    // בסל המשותף: חלב, לחם וביצים
    expect(common).toHaveLength(EXPECTED.commonItems);
    // הפריט החסר: החומוס
    expect(missing.map((item) => item.barcode)).toEqual(EXPECTED.missingBarcodes);
    // והרשתות שבהן כן מוכרים חומוס: כולן חוץ מאושר עד
    const foundIn = CHAIN_IDS.filter((chain) => productOf(missing[0].barcode).prices[chain] !== undefined);
    expect(foundIn).toEqual(EXPECTED.missingFoundIn);
  });

  // מחשבת מחדש את הסכומים מהמחירים, ומשווה לתשובה שנכתבה ביד ב-EXPECTED.
  // אם טעיתי בחישוב הידני, הבדיקה הזו תיכשל ותראה איפה.
  test("the hand-calculated totals, cheapest chain and budget left are right", () => {
    const common = TEST_LIST.filter((item) => isCommon(item.barcode));
    for (const chain of CHAIN_IDS) {
      // הסכום ברשת, באגורות: מחיר × כמות, לכל פריט בסל המשותף
      const agorot = common.reduce(
        (sum, item) => sum + toAgorot(productOf(item.barcode).prices[chain]!) * item.quantity,
        0,
      );
      // הסכום שווה לחישוב הידני
      expect(agorot).toBe(toAgorot(EXPECTED.totals[chain]));
      // מה שנשאר מהתקציב (36 ₪) שווה לחישוב הידני
      expect(EXPECTED.budget * 100 - agorot).toBe(toAgorot(EXPECTED.budgetLeft[chain]));
    }
    // ממיינים את הרשתות מהזולה ליקרה; הראשונה צריכה להיות רמי לוי
    const cheapest = [...CHAIN_IDS].sort((a, b) => EXPECTED.totals[a] - EXPECTED.totals[b])[0];
    expect(cheapest).toBe(EXPECTED.cheapestChain);
  });
});
