/**
 * הגדרות Jest לבדיקות של פונקציות הענן (משימה 30).
 * הבדיקות נמצאות בתיקייה test, מחוץ ל-src, כדי שלא ייכנסו לקוד שעולה לשרת (lib).
 * ts-jest מתרגם את TypeScript בזמן הבדיקה, לפי tsconfig.test.json.
 */
module.exports = {
  // הבדיקות רצות בסביבת Node.js (כמו השרת), ולא בסביבת דפדפן
  testEnvironment: "node",
  // קובצי הבדיקות רצים אחד אחרי השני: כולם משתמשים באותו אמולטור של Firestore,
  // ו-compareBasket.test.ts מוחק את הנתונים לפני כל בדיקה, גם נתונים של בדיקה אחרת שרצה במקביל
  maxWorkers: 1,
  // איפה לחפש בדיקות: רק בתיקייה test
  roots: ["<rootDir>/test"],
  // איזה קבצים הם בדיקות: כל קובץ שנגמר ב-.test.ts
  testMatch: ["**/*.test.ts"],
  // קבצי TypeScript (.ts) עוברים דרך ts-jest, שמתרגם אותם ל-JavaScript שאפשר להריץ
  transform: {
    "^.+\\.ts$": ["ts-jest", {tsconfig: "tsconfig.test.json"}],
  },
};
