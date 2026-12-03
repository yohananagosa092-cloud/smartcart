/**
 * נתוני בדיקה ל-compareBasket (משימה 30): "רשימת בדיקה" קטנה עם מחירים בחמש הרשתות,
 * והתוצאה הצפויה שחושבה ביד. התרחישים במשימות 34, 37 ו-46 ישתמשו בהם.
 *
 * הרעיון: אם נותנים לפונקציה רשימה שהתשובה עליה ידועה מראש, אפשר לבדוק אוטומטית שהיא מחשבת נכון.
 *
 * רשימת הבדיקה: חלב ×2, לחם ×1, ביצים ×1, חומוס ×3.
 * החומוס חסר באושר עד, ולכן הוא לא בסל המשותף ונכנס ל-missingItems.
 */
import {CHAIN_IDS, ChainId} from "../src/models";

/** מחיר ליחידה בשקלים בכל רשת. רשת שחסרה במפה = המוצר לא נמכר בה. */
export type Prices = Partial<Record<ChainId, number>>;

/** מוצר בקטלוג הבדיקה: ברקוד, שם, ומחיר בכל רשת שמוכרת אותו. */
export interface TestProduct {
  barcode: string;
  name: string;
  prices: Prices;
}

/** פריט ברשימת הקניות של הבדיקה: איזה מוצר (לפי ברקוד) ובאיזו כמות. */
export interface TestItem {
  barcode: string;
  name: string;
  quantity: number;
}

/**
 * עוזרת קטנה: בונה מחירים למוצר שנמכר בכל חמש הרשתות, לפי הסדר הקבוע
 * רמי לוי, שופרסל, יוחננוף, חצי חינם, אושר עד.
 */
const allChains = (
  ramiLevy: number,
  shufersal: number,
  yochananof: number,
  chatziHinam: number,
  osherAd: number,
): Prices => ({ramiLevy, shufersal, yochananof, chatziHinam, osherAd});

/** קטלוג הבדיקה: ארבעה מוצרים. המחירים מומצאים לצורך הבדיקה ואינם מחירים אמיתיים. */
export const PRODUCTS: TestProduct[] = [
  // נמכר בכל הרשתות; הזול ביותר ברמי לוי
  {barcode: "7290000000017", name: "חלב 3%", prices: allChains(6.9, 7.2, 7.1, 6.95, 7.0)},
  // נמכר בכל הרשתות; הזול ביותר ברמי לוי
  {barcode: "7290000000024", name: "לחם אחיד", prices: allChains(8.5, 9.9, 9.4, 8.9, 8.7)},
  // נמכר בכל הרשתות; הזול ביותר בחצי חינם
  {barcode: "7290000000031", name: "ביצים L", prices: allChains(12.9, 13.5, 13.2, 12.8, 13.1)},
  // נמכר רק בארבע רשתות: אין אותו באושר עד, ולכן הוא "פריט חסר"
  {
    barcode: "7290000000048",
    name: "חומוס",
    prices: {ramiLevy: 5.9, shufersal: 6.2, yochananof: 6.1, chatziHinam: 5.8},
  },
];

/** רשימת הקניות של הבדיקה: מה "המשתמשת" שמה ברשימה, ובאיזו כמות. */
export const TEST_LIST: TestItem[] = [
  {barcode: "7290000000017", name: "חלב 3%", quantity: 2},
  {barcode: "7290000000024", name: "לחם אחיד", quantity: 1},
  {barcode: "7290000000031", name: "ביצים L", quantity: 1},
  {barcode: "7290000000048", name: "חומוס", quantity: 3},
];

/**
 * התוצאה הצפויה, מחושבת ביד באגורות (חלב ×2 + לחם + ביצים; החומוס לא נספר):
 * רמי לוי 1380+850+1290 = 3520 · שופרסל 1440+990+1350 = 3780 · יוחננוף 1420+940+1320 = 3680
 * חצי חינם 1390+890+1280 = 3560 · אושר עד 1400+870+1310 = 3580
 */
export const EXPECTED = {
  /** כמה פריטים בסל המשותף (נמכרים בכל חמש הרשתות): חלב, לחם, ביצים. */
  commonItems: 3,
  /** הברקודים של הפריטים החסרים: רק החומוס. */
  missingBarcodes: ["7290000000048"],
  /** הרשתות שבהן כן נמצא החומוס: כולן חוץ מאושר עד. */
  missingFoundIn: ["ramiLevy", "shufersal", "yochananof", "chatziHinam"] as ChainId[],
  /** הסכום של הסל המשותף בכל רשת, בשקלים. */
  totals: {ramiLevy: 35.2, shufersal: 37.8, yochananof: 36.8, chatziHinam: 35.6, osherAd: 35.8},
  /** הרשת עם הסכום הנמוך ביותר. */
  cheapestChain: "ramiLevy" as ChainId,
  /** תקציב לדוגמה להשוואה לפי תקציב, בשקלים. */
  budget: 36,
  /** כמה נשאר מהתקציב בכל רשת: 36 פחות הסכום. מספר שלילי = חריגה. */
  budgetLeft: {ramiLevy: 0.8, shufersal: -1.8, yochananof: -0.8, chatziHinam: 0.4, osherAd: 0.2},
};

/** רשימת חמש הרשתות, מועברת הלאה לבדיקות מתוך המודל של השרת. */
export {CHAIN_IDS};
