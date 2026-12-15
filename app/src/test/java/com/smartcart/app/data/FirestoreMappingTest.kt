package com.smartcart.app.data

import com.smartcart.app.data.model.ChainId
import com.smartcart.app.data.model.IngestStatus
import com.smartcart.app.data.model.User
import com.smartcart.app.data.source.chainFromData
import com.smartcart.app.data.source.newUserData
import com.smartcart.app.data.source.productFromData
import com.smartcart.app.data.source.userFromData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * בדיקות להמרה מדפים של Firestore לאובייקטים של האפליקציה (אינטגרציה 1).
 * הנתונים כתובים כאן כמו ש-ingestPrices והאפליקציה שומרות אותם לפי docs/data-model.md.
 * במקום Timestamp של Firebase, התאריכים כאן הם מספרים (מילישניות).
 */
class FirestoreMappingTest {

    /** ממיר תאריכים לבדיקות: מספר נשאר מספר, כל ערך אחר הוא "אין תאריך". */
    private val millis: (Any?) -> Long? = { it as? Long }

    // ---------- users ----------

    /** פרופיל שלם הופך למשתמשת עם כל השדות. */
    @Test
    fun userWithAllFields() {
        val user = userFromData(
            "u1",
            mapOf("email" to "dana@example.com", "displayName" to "דנה", "createdAt" to 1000L, "comparisonCount" to 3L),
            millis,
        )
        assertEquals(User("u1", "dana@example.com", "דנה", 1000L, 3), user)
    }

    /** דף בלי שם הוא לא פרופיל תקין. */
    @Test
    fun userWithoutNameIsNull() {
        assertNull(userFromData("u1", mapOf("email" to "dana@example.com"), millis))
    }

    /** ביצירה נכתבים בדיוק 4 השדות שכללי האבטחה מתירים, והמונה מתחיל ב-0. */
    @Test
    fun newUserHasOnlyAllowedFields() {
        val data = newUserData(User("u1", "dana@example.com", "דנה", 0L, comparisonCount = 7), "SERVER_TIME")
        assertEquals(setOf("email", "displayName", "createdAt", "comparisonCount"), data.keys)
        assertEquals(0, data["comparisonCount"])
        assertEquals("SERVER_TIME", data["createdAt"])
    }

    // ---------- products ----------

    /** מוצר עם מחירים בשתי רשתות. */
    @Test
    fun productWithTwoChains() {
        val product = productFromData(
            "7290000000001",
            mapOf(
                "name" to "חלב תנובה 3%",
                "brand" to "תנובה",
                "unitDescription" to "1 ליטר",
                "searchPrefixes" to listOf("חל", "חלב", "תנ"),
                "prices" to mapOf(
                    "ramiLevy" to mapOf("price" to 6.9, "updatedAt" to 500L),
                    "shufersal" to mapOf("price" to 7L, "updatedAt" to 600L),
                ),
            ),
            millis,
        )!!
        assertEquals("חלב תנובה 3%", product.name)
        assertEquals("1 ליטר", product.unitDescription)
        assertEquals(6.9, product.prices.getValue(ChainId.RAMI_LEVY).price, 0.0)
        // מחיר שלם (Long) הופך ל-Double
        assertEquals(7.0, product.prices.getValue(ChainId.SHUFERSAL).price, 0.0)
        assertEquals(600L, product.prices.getValue(ChainId.SHUFERSAL).updatedAt)
    }

    /** רשת לא מוכרת או מחיר חסר לא נכנסים למחירים. */
    @Test
    fun productSkipsUnknownChainAndMissingPrice() {
        val product = productFromData(
            "1",
            mapOf(
                "name" to "לחם",
                "prices" to mapOf(
                    "unknownChain" to mapOf("price" to 5.0),
                    "yochananof" to mapOf("updatedAt" to 1L),
                    "osherAd" to mapOf("price" to 4.5),
                ),
            ),
            millis,
        )!!
        assertEquals(setOf(ChainId.OSHER_AD), product.prices.keys)
        // שדות חסרים הופכים לטקסט ריק
        assertEquals("", product.brand)
    }

    /** דף מוצר בלי שם לא מוצג בחיפוש. */
    @Test
    fun productWithoutNameIsNull() {
        assertNull(productFromData("1", mapOf("brand" to "תנובה"), millis))
    }

    // ---------- chains ----------

    /** רשת עם קליטה מוצלחת. */
    @Test
    fun chainWithLastRun() {
        val chain = chainFromData(
            "chatziHinam",
            mapOf("displayName" to "חצי חינם", "lastSuccessAt" to 900L, "lastStatus" to "SUCCESS", "itemCount" to 1200L),
            millis,
        )!!
        assertEquals(ChainId.CHATZI_HINAM, chain.id)
        assertEquals(900L, chain.lastSuccessAt)
        assertEquals(IngestStatus.SUCCESS, chain.lastStatus)
        assertEquals(1200, chain.itemCount)
    }

    /** רשת שעוד לא נקלטה: אין תאריך ואין סטטוס, והשם נלקח מהרשימה הקבועה. */
    @Test
    fun chainBeforeFirstRun() {
        val chain = chainFromData("osherAd", emptyMap(), millis)!!
        assertEquals("אושר עד", chain.displayName)
        assertNull(chain.lastSuccessAt)
        assertNull(chain.lastStatus)
    }

    /** מזהה רשת לא מוכר לא הופך לרשת. */
    @Test
    fun unknownChainIsNull() {
        assertNull(chainFromData("victory", emptyMap(), millis))
    }
}
