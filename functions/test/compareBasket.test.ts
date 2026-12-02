/**
 * תרחישי הבדיקה של compareBasket, לפי docs/api-spec.md וסעיף 3.4 באפיון (משימה 30).
 *
 * הפונקציה עוד לא נכתבה (משימות 32, 35, 38 של הודיה), ולכן כל תרחיש מסומן test.todo:
 * Jest מציג אותו כ"ממתין" ולא כנכשל. כשהפונקציה תהיה מוכנה, כל todo יהפוך לבדיקה מלאה
 * שמריצה את הפונקציה על נתוני fixtures.ts ומשווה ל-EXPECTED (משימות 34, 37, 46).
 */

describe("compareBasket: checks before computing, in the spec's order", () => {
  test.todo("a call without a signed-in user is rejected with unauthenticated");
  test.todo("a missing comparisons/{comparisonId} document is rejected with invalid-argument");
  test.todo("a comparison requested by another user is rejected with invalid-argument");
  test.todo("a comparison whose listId differs from the call's listId is rejected with invalid-argument");
  test.todo("a comparison that is not PENDING (e.g. already DONE) is rejected with invalid-argument");
  test.todo("a user who is not in memberUids gets permission-denied with reason NOT_MEMBER");
  test.todo("a list without items gets failed-precondition with reason LIST_EMPTY");
  test.todo("a BUDGET comparison with budget 0, 10001, 12.5 or null gets invalid-argument with reason INVALID_BUDGET");
  test.todo("a BUDGET comparison with budget 1 or 10000 is accepted");
});

describe("compareBasket: what it writes", () => {
  test.todo("returns { comparisonId, status: DONE }");
  test.todo("the comparison ends with status DONE, step 5, a result and computeTimeMs");
  test.todo("the list gets lastComparisonId, lastCheapestChain and lastCheapestTotal");
  test.todo("a BUDGET comparison saves lastBudget on the list");
  test.todo("the user's comparisonCount grows by 1");
  test.todo("an error during the computation leaves status FAILED with the reason in error");
});

describe("compareBasket: the computation (spec 3.4) on the test list in fixtures.ts", () => {
  test.todo("commonItems counts only items found in all five chains (3)");
  test.todo("an item missing in one chain goes to missingItems with the chains it was found in (hummus)");
  test.todo("totals per chain match the hand calculation (EXPECTED.totals)");
  test.todo("cheapestChain is the chain with the lowest total (ramiLevy)");
  test.todo("when two chains tie on the lowest total, both are cheapest");
  test.todo("a chain without any prices (failed ingestion) is unavailable and not in the common basket");
  test.todo("BUDGET: budgetLeft is budget minus the total in each chain, negative when over (EXPECTED.budgetLeft)");
  test.todo("LIST: budget and budgetLeft are null");
  test.todo("amounts are rounded to two decimals, computed in agorot");
});
