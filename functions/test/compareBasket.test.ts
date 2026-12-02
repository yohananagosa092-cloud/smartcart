/**
 * תרחישי הבדיקה של compareBasket, לפי docs/api-spec.md וסעיף 3.4 באפיון (משימה 30).
 *
 * מה זה compareBasket: פונקציית הענן שמחשבת כמה עולה רשימת הקניות בכל אחת מחמש הרשתות,
 * ומוצאת את הרשת הזולה. האפליקציה קוראת לה במסך 11 ("התחילי השוואה").
 *
 * למה הכול מסומן test.todo: הפונקציה עוד לא נכתבה (משימות 32, 35, 38 של הודיה).
 * test.todo הוא "תרחיש ממתין": Jest מציג אותו ברשימה אבל לא מריץ אותו ולא מסמן אותו כנכשל.
 * כשהפונקציה תהיה מוכנה, כל todo יהפוך לבדיקה מלאה שמריצה את הפונקציה על נתוני fixtures.ts
 * ומשווה את התוצאה ל-EXPECTED (משימות 34, 37, 46).
 *
 * מילון קצר:
 * - describe: קבוצה של בדיקות שקשורות זו לזו (כמו כותרת של פרק).
 * - test / test.todo: בדיקה אחת (או בדיקה ממתינה).
 * - HttpsError: הדרך שבה פונקציית ענן מחזירה שגיאה לאפליקציה. יש לה קוד כללי
 *   (למשל permission-denied) וסיבה מדויקת ב-details.reason (למשל NOT_MEMBER).
 */

/**
 * קבוצה 1: הבדיקות שהפונקציה עושה לפני שהיא מתחילה לחשב.
 * לפי המפרט הן נעשות בסדר קבוע, ואם בדיקה נכשלת הפונקציה עוצרת ומחזירה שגיאה.
 * המטרה: שאף אחד לא יוכל להשוות רשימה שאינה שלו, ושלא יישמר חישוב על קלט שגוי.
 */
describe("compareBasket: checks before computing, in the spec's order", () => {
  // משתמשת שלא מחוברת לאפליקציה לא יכולה להפעיל את הפונקציה בכלל.
  // צפוי: שגיאה unauthenticated ("לא מזוהה").
  test.todo("a call without a signed-in user is rejected with unauthenticated");

  // האפליקציה יוצרת קודם מסמך השוואה ב-comparisons ורק אז קוראת לפונקציה.
  // אם המסמך לא קיים (מזהה שגוי), אין מה לחשב. צפוי: invalid-argument ("קלט שגוי").
  test.todo("a missing comparisons/{comparisonId} document is rejected with invalid-argument");

  // משתמשת לא יכולה להפעיל השוואה שמשתמשת אחרת יצרה (השדה requestedBy הוא של מישהי אחרת).
  // צפוי: invalid-argument.
  test.todo("a comparison requested by another user is rejected with invalid-argument");

  // מסמך ההשוואה שייך לרשימה אחת, והקריאה שלחה מזהה של רשימה אחרת: חוסר התאמה.
  // צפוי: invalid-argument.
  test.todo("a comparison whose listId differs from the call's listId is rejected with invalid-argument");

  // אפשר לחשב השוואה רק פעם אחת: רק כשהסטטוס שלה PENDING ("ממתינה").
  // השוואה שכבר הסתיימה (DONE) לא תחושב שוב. צפוי: invalid-argument.
  test.todo("a comparison that is not PENDING (e.g. already DONE) is rejected with invalid-argument");

  // רק מי שמשתתפת ברשימה (מופיעה ב-memberUids) יכולה להשוות אותה.
  // צפוי: permission-denied ("אין הרשאה") עם הסיבה NOT_MEMBER.
  test.todo("a user who is not in memberUids gets permission-denied with reason NOT_MEMBER");

  // אין טעם להשוות רשימה ריקה. במסך 10 הכפתור מושבת, אבל השרת בודק שוב ליתר ביטחון.
  // צפוי: failed-precondition ("תנאי לא מתקיים") עם הסיבה LIST_EMPTY.
  test.todo("a list without items gets failed-precondition with reason LIST_EMPTY");

  // בהשוואה לפי תקציב, התקציב חייב להיות מספר שלם בין 1 ל-10,000 ש"ח.
  // בודקים ערכים שגויים: 0 (קטן מדי), 10001 (גדול מדי), 12.5 (לא שלם), null (חסר).
  // צפוי: invalid-argument עם הסיבה INVALID_BUDGET.
  test.todo("a BUDGET comparison with budget 0, 10001, 12.5 or null gets invalid-argument with reason INVALID_BUDGET");

  // בדיקת הגבולות מהצד השני: 1 ו-10,000 הם הערכים הקיצוניים שעדיין מותרים, ולכן צריכים לעבור.
  test.todo("a BUDGET comparison with budget 1 or 10000 is accepted");
});

/**
 * קבוצה 2: מה הפונקציה שומרת ב-Firestore כשהיא מצליחה (או נכשלת באמצע).
 * המסכים באפליקציה קוראים את הנתונים האלה, ולכן הם חייבים להיות שם ובשמות הנכונים.
 */
describe("compareBasket: what it writes", () => {
  // התשובה שחוזרת לאפליקציה מיד: המזהה של ההשוואה והסטטוס DONE ("הסתיימה").
  test.todo("returns { comparisonId, status: DONE }");

  // מסמך ההשוואה מתעדכן לסיום: status = DONE, step = 5 (השלב האחרון במסך 12),
  // result עם התוצאה, ו-computeTimeMs = כמה מילישניות לקח החישוב.
  test.todo("the comparison ends with status DONE, step 5, a result and computeTimeMs");

  // גם הרשימה עצמה מתעדכנת בתוצאה האחרונה, כדי שמסך הבית (06) יציג "רמי לוי · 35.20 ₪".
  test.todo("the list gets lastComparisonId, lastCheapestChain and lastCheapestTotal");

  // בהשוואה לפי תקציב נשמר גם התקציב ברשימה, כדי שבפעם הבאה מסך 11 יציע אותו שוב,
  // ושמסך 10 יציג כמה נשאר מהתקציב.
  test.todo("a BUDGET comparison saves lastBudget on the list");

  // מונה ההשוואות של המשתמשת גדל ב-1. הוא מוצג במסך הפרופיל (03).
  test.todo("the user's comparisonCount grows by 1");

  // אם משהו נכשל באמצע החישוב (למשל תקלה בקריאת המחירים), ההשוואה לא נשארת "תקועה":
  // הסטטוס הופך ל-FAILED וקוד השגיאה נשמר בשדה error, כדי שהמסך יציג הודעה.
  test.todo("an error during the computation leaves status FAILED with the reason in error");
});

/**
 * קבוצה 3: החישוב עצמו (אלגוריתם בסעיף 3.4 באפיון), על רשימת הבדיקה מ-fixtures.ts.
 * כאן משווים את מה שהפונקציה חישבה לתשובה שחושבה ביד (EXPECTED).
 */
describe("compareBasket: the computation (spec 3.4) on the test list in fixtures.ts", () => {
  // "הסל המשותף" = רק מוצרים שנמכרים בכל חמש הרשתות, כדי שההשוואה תהיה הוגנת.
  // ברשימת הבדיקה: חלב, לחם וביצים (3). החומוס לא, כי אין אותו באושר עד.
  test.todo("commonItems counts only items found in all five chains (3)");

  // מוצר שחסר ברשת אחת לפחות לא נכנס לסכומים, אבל מוצג למשתמשת כ"חסר" (מסך 13),
  // יחד עם הרשתות שבהן כן מצאו אותו. ברשימת הבדיקה: החומוס, שנמצא בכל הרשתות חוץ מאושר עד.
  test.todo("an item missing in one chain goes to missingItems with the chains it was found in (hummus)");

  // הסכום בכל רשת = סכום של (מחיר × כמות) על כל הפריטים בסל המשותף.
  // התשובה הנכונה חושבה ביד ונמצאת ב-EXPECTED.totals (למשל רמי לוי 35.20 ₪).
  test.todo("totals per chain match the hand calculation (EXPECTED.totals)");

  // הרשת הזולה היא זו עם הסכום הנמוך ביותר. ברשימת הבדיקה: רמי לוי.
  test.todo("cheapestChain is the chain with the lowest total (ramiLevy)");

  // מקרה קצה: שתי רשתות יוצאות בדיוק באותו סכום נמוך. לפי המפרט שתיהן נחשבות הזולות,
  // והפונקציה לא בוחרת אחת מהן באקראי.
  test.todo("when two chains tie on the lowest total, both are cheapest");

  // מקרה קצה: קליטת המחירים של רשת אחת נכשלה, ואין לה מחירים בכלל.
  // הרשת מסומנת "לא זמינה", ולא גורמת לכל המוצרים להיחשב "חסרים".
  test.todo("a chain without any prices (failed ingestion) is unavailable and not in the common basket");

  // בהשוואה לפי תקציב: כמה נשאר בכל רשת = התקציב פחות הסכום. מספר שלילי = חריגה מהתקציב.
  // ברשימת הבדיקה, עם תקציב של 36 ₪: ברמי לוי נשארים 0.80 ₪, ובשופרסל יש חריגה של 1.80 ₪.
  test.todo("BUDGET: budgetLeft is budget minus the total in each chain, negative when over (EXPECTED.budgetLeft)");

  // בהשוואה לפי רשימה אין תקציב, ולכן השדות budget ו-budgetLeft ריקים (null).
  test.todo("LIST: budget and budgetLeft are null");

  // מחשב שמחשב בשקלים עם נקודה עשרונית יכול לטעות בעיגול (למשל 0.1 + 0.2 = 0.30000000000000004).
  // לכן המפרט דורש לחשב באגורות (מספרים שלמים) ולהציג בשקלים עם שתי ספרות אחרי הנקודה.
  test.todo("amounts are rounded to two decimals, computed in agorot");
});
