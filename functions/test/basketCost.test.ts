/**
 * משימה 34: בדיקות לחישוב עלות הסל. עשרה תרחישים על נתונים מדומים.
 *
 * מה נבדק: הפונקציה computeComparison של הודיה (משימה 32), החלק של compareBasket שמחשב
 * כמה עולה הסל בכל רשת. היא לא ניגשת ל-Firestore, ולכן הבדיקות רצות מהר ובלי אמולטור.
 *
 * הנוסחה (אפיון 3.4): עלות הסל ברשת = סכום של (כמות × מחיר ליחידה) על הפריטים שנמכרים בכל הרשתות.
 * כל תוצאה צפויה כאן חושבה ביד, באגורות, ורשומה בהערה ליד הבדיקה.
 *
 * מילון קצר:
 * - toBe: שוויון מדויק. משתמשים בו גם לסכומים, כדי לוודא שאין שגיאות עיגול (כמו 0.30000000000000004).
 * - toEqual: שוויון של אובייקט שלם, שדה אחרי שדה.
 */

import {CatalogPrices, computeComparison} from "../src/compare/computeComparison";
import {CHAIN_IDS, ChainId} from "../src/models";
import {EXPECTED, PRODUCTS, TEST_LIST, TestProduct} from "./fixtures";

/** בונה קטלוג מחירים (ברקוד ← מחיר בכל רשת) מרשימת מוצרים, כמו שהפונקציה מקבלת אותו. */
const catalogOf = (products: TestProduct[]): CatalogPrices =>
  new Map(products.map((product) => [product.barcode, product.prices]));

/** קטלוג הבדיקה המשותף: חלב, לחם, ביצים וחומוס (המחירים ב-fixtures.ts). */
const CATALOG = catalogOf(PRODUCTS);

/** כל חמש הרשתות זמינות, כלומר לכולן יש מחירים. */
const ALL_CHAINS: ChainId[] = [...CHAIN_IDS];

/** מוצא פריט ברשימת הבדיקה לפי השם שלו, ומחזיר אותו עם כמות אחרת. */
const item = (name: string, quantity: number) => {
  const found = TEST_LIST.find((entry) => entry.name === name);
  if (!found) throw new Error(`אין ברשימת הבדיקה פריט בשם ${name}`);
  return {...found, quantity};
};

describe("משימה 34: חישוב עלות הסל", () => {
  // תרחיש 1: מוצר אחד בכמות 1, ולכן הסכום בכל רשת שווה בדיוק למחיר המוצר באותה רשת
  test("סל עם מוצר אחד בכמות 1 עולה בכל רשת בדיוק את מחיר המוצר", () => {
    const r = computeComparison([item("לחם אחיד", 1)], CATALOG, ALL_CHAINS, null);
    expect(r.totals).toEqual({ramiLevy: 8.5, shufersal: 9.9, yochananof: 9.4, chatziHinam: 8.9, osherAd: 8.7});
  });

  // תרחיש 2: הכמות מוכפלת במחיר. חלב × 3: רמי לוי 690×3 = 2070 אגורות, חצי חינם 695×3 = 2085 אגורות
  test("הכמות מוכפלת במחיר: 3 חלב", () => {
    const r = computeComparison([item("חלב 3%", 3)], CATALOG, ALL_CHAINS, null);
    expect(r.totals).toEqual({ramiLevy: 20.7, shufersal: 21.6, yochananof: 21.3, chatziHinam: 20.85, osherAd: 21});
  });

  // תרחיש 3: בלי שגיאות עיגול. ב-JavaScript ‏0.1 × 3 + 0.2 יוצא 0.5000000000000001,
  // אבל הפונקציה מחשבת באגורות: 10×3 + 20 = 50 אגורות = 0.50 בדיוק
  test("סכומים קטנים יוצאים מדויקים, בלי שגיאות עיגול של מספרים עשרוניים", () => {
    const cheap = catalogOf([
      {barcode: "1", name: "סוכריה", prices: {ramiLevy: 0.1, shufersal: 0.1, yochananof: 0.1, chatziHinam: 0.1, osherAd: 0.1}},
      {barcode: "2", name: "מסטיק", prices: {ramiLevy: 0.2, shufersal: 0.2, yochananof: 0.2, chatziHinam: 0.2, osherAd: 0.2}},
    ]);
    const r = computeComparison(
      [{barcode: "1", name: "סוכריה", quantity: 3}, {barcode: "2", name: "מסטיק", quantity: 1}],
      cheap, ALL_CHAINS, null);
    expect(r.totals.ramiLevy).toBe(0.5);
  });

  // תרחיש 4: הכמות המקסימלית ברשימה (999) עם מחיר עם אגורות: 999 × 999 = 998,001 אגורות = 9,980.01 ₪
  test("כמות מקסימלית 999 במחיר 9.99 יוצאת 9,980.01 בדיוק", () => {
    const expensive = catalogOf([
      {barcode: "3", name: "שוקולד", prices: {ramiLevy: 9.99, shufersal: 9.99, yochananof: 9.99, chatziHinam: 9.99, osherAd: 9.99}},
    ]);
    const r = computeComparison([{barcode: "3", name: "שוקולד", quantity: 999}], expensive, ALL_CHAINS, null);
    expect(r.totals.shufersal).toBe(9980.01);
  });

  // תרחיש 5: סדר הפריטים ברשימה לא משנה את הסכום (חיבור לא תלוי בסדר)
  test("אותה רשימה בסדר הפוך נותנת את אותם סכומים", () => {
    const forward = computeComparison(TEST_LIST, CATALOG, ALL_CHAINS, null);
    const reversed = computeComparison([...TEST_LIST].reverse(), CATALOG, ALL_CHAINS, null);
    expect(reversed.totals).toEqual(forward.totals);
  });

  // תרחיש 6: החומוס חסר באושר עד, ולכן הוא לא נספר בסכום של אף רשת.
  // הסכומים עם החומוס ובלעדיו צריכים לצאת זהים
  test("פריט שחסר ברשת אחת לא מוסיף לסכום באף רשת", () => {
    const withHummus = computeComparison(TEST_LIST, CATALOG, ALL_CHAINS, null);
    const withoutHummus = computeComparison(
      TEST_LIST.filter((entry) => entry.name !== "חומוס"), CATALOG, ALL_CHAINS, null);
    expect(withHummus.totals).toEqual(withoutHummus.totals);
    expect(withHummus.totals).toEqual(EXPECTED.totals);
  });

  // תרחיש 7: הפירוט לפי מוצר ברשת שבחרו. שורת החלב בשופרסל: 2 × 7.20 = 14.40
  test("בפירוט לפי מוצר, העלות של כל שורה היא כמות × מחיר ליחידה", () => {
    const r = computeComparison(TEST_LIST, CATALOG, ALL_CHAINS, null);
    const milk = r.breakdown.shufersal?.items.find((line) => line.name === "חלב 3%");
    expect(milk).toMatchObject({quantity: 2, unitPrice: 7.2, cost: 14.4});
  });

  // תרחיש 8: הרשת הזולה תלויה במה שיש בסל.
  // ביצים לבד: חצי חינם 12.80 היא הזולה. לחם לבד: רמי לוי 8.50 היא הזולה
  test("הרשת הזולה משתנה לפי המוצרים שבסל", () => {
    expect(computeComparison([item("ביצים L", 1)], CATALOG, ALL_CHAINS, null).cheapestChain).toBe("chatziHinam");
    expect(computeComparison([item("לחם אחיד", 1)], CATALOG, ALL_CHAINS, null).cheapestChain).toBe("ramiLevy");
  });

  // תרחיש 9: קליטת המחירים של רמי לוי נכשלה. אין לה סכום,
  // והזולה נבחרת מבין ארבע הרשתות שנשארו: חצי חינם, 35.60
  test("כשרשת לא זמינה, הסכומים והרשת הזולה מחושבים רק על הרשתות שנשארו", () => {
    const withoutRamiLevy = ALL_CHAINS.filter((chain) => chain !== "ramiLevy");
    const r = computeComparison(TEST_LIST, CATALOG, withoutRamiLevy, null);
    expect(r.totals.ramiLevy).toBeUndefined();
    expect(r.cheapestChain).toBe("chatziHinam");
    expect(r.totals.chatziHinam).toBe(35.6);
  });

  // תרחיש 10: תקציב ששווה בדיוק לסכום ברמי לוי (35.20). נשאר 0, לא חריגה.
  // בשופרסל: 3520 − 3780 = −260 אגורות, כלומר חריגה של 2.60
  test("תקציב ששווה בדיוק לסכום משאיר 0, ורשת יקרה יותר מקבלת מספר שלילי", () => {
    const r = computeComparison(TEST_LIST, CATALOG, ALL_CHAINS, 35.2);
    expect(r.budgetLeft?.ramiLevy).toBe(0);
    expect(r.budgetLeft?.shufersal).toBe(-2.6);
  });
});
