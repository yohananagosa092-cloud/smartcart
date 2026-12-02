/**
 * הגדרות Jest לבדיקות של פונקציות הענן (משימה 30).
 * הבדיקות נמצאות בתיקייה test, מחוץ ל-src, כדי שלא ייכנסו לקוד שעולה לשרת (lib).
 * ts-jest מתרגם את TypeScript בזמן הבדיקה, לפי tsconfig.test.json.
 */
module.exports = {
  testEnvironment: "node",
  roots: ["<rootDir>/test"],
  testMatch: ["**/*.test.ts"],
  transform: {
    "^.+\\.ts$": ["ts-jest", {tsconfig: "tsconfig.test.json"}],
  },
};
