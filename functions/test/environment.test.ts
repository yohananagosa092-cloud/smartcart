/**
 * בדיקה שסביבת הבדיקות עובדת (משימה 30), ושהתוצאה הצפויה ב-fixtures.ts נכונה.
 * כך, כשהבדיקות של compareBasket ייכשלו, נדע שהבעיה בפונקציה ולא בנתוני הבדיקה.
 */
import {CHAIN_IDS, LIMITS} from "../src/models";
import {EXPECTED, PRODUCTS, TEST_LIST} from "./fixtures";

/** שקלים לאגורות. החישוב באגורות (מספרים שלמים) מונע שגיאות עיגול, כמו שכתוב במפרט. */
const toAgorot = (shekels: number) => Math.round(shekels * 100);

const productOf = (barcode: string) => {
  const product = PRODUCTS.find((p) => p.barcode === barcode);
  if (!product) throw new Error(`no product ${barcode} in fixtures`);
  return product;
};

describe("test environment", () => {
  test("Jest runs TypeScript and can import the server models", () => {
    expect(CHAIN_IDS).toHaveLength(5);
    expect(LIMITS.budgetMax).toBe(10000);
  });
});

describe("test list fixture", () => {
  const isCommon = (barcode: string) =>
    CHAIN_IDS.every((chain) => productOf(barcode).prices[chain] !== undefined);

  test("every item in the list is in the product catalog", () => {
    for (const item of TEST_LIST) expect(() => productOf(item.barcode)).not.toThrow();
  });

  test("the common basket and the missing items match the expected result", () => {
    const common = TEST_LIST.filter((item) => isCommon(item.barcode));
    const missing = TEST_LIST.filter((item) => !isCommon(item.barcode));

    expect(common).toHaveLength(EXPECTED.commonItems);
    expect(missing.map((item) => item.barcode)).toEqual(EXPECTED.missingBarcodes);
    const foundIn = CHAIN_IDS.filter((chain) => productOf(missing[0].barcode).prices[chain] !== undefined);
    expect(foundIn).toEqual(EXPECTED.missingFoundIn);
  });

  test("the hand-calculated totals, cheapest chain and budget left are right", () => {
    const common = TEST_LIST.filter((item) => isCommon(item.barcode));
    for (const chain of CHAIN_IDS) {
      const agorot = common.reduce(
        (sum, item) => sum + toAgorot(productOf(item.barcode).prices[chain]!) * item.quantity,
        0,
      );
      expect(agorot).toBe(toAgorot(EXPECTED.totals[chain]));
      expect(EXPECTED.budget * 100 - agorot).toBe(toAgorot(EXPECTED.budgetLeft[chain]));
    }
    const cheapest = [...CHAIN_IDS].sort((a, b) => EXPECTED.totals[a] - EXPECTED.totals[b])[0];
    expect(cheapest).toBe(EXPECTED.cheapestChain);
  });
});
