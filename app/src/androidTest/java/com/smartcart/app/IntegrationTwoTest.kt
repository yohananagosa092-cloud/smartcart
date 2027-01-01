package com.smartcart.app

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.firestore
import com.smartcart.app.data.auth.AuthRepository
import com.smartcart.app.data.auth.FirebaseAuthService
import com.smartcart.app.data.model.ChainId
import com.smartcart.app.data.model.ComparisonMode
import com.smartcart.app.data.model.ComparisonStatus
import com.smartcart.app.data.model.Product
import com.smartcart.app.data.repository.ComparisonRepository
import com.smartcart.app.data.repository.ItemRepository
import com.smartcart.app.data.repository.ListRepository
import com.smartcart.app.data.repository.ProductRepository
import com.smartcart.app.data.repository.UserRepository
import com.smartcart.app.data.source.FirestoreDataSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * בדיקת אינטגרציה 2 (משימה 50) על טלפון, מול Firebase האמיתי של הפרויקט (dev):
 * השוואת סל מההתחלה עד הסוף, והשוואה של התוצאה לחישוב ידני.
 *
 * הזרימה: הרשמה ← רשימה ← ארבעה מוצרים אמיתיים מהקטלוג (אחד בכמות 2) ←
 * השוואה לפי תקציב בשרת (compareBasket) ← חישוב ידני כאן מאותם מחירים ← השוואה בין השניים.
 *
 * החישוב הידני כתוב כאן מחדש, בלי להשתמש בקוד של השרת: סל משותף = מוצרים שיש להם מחיר
 * בכל רשת זמינה; עלות = סכום של כמות × מחיר באגורות; הזולה = העלות הנמוכה; יתרה = תקציב פחות עלות.
 * כל המספרים נכתבים ללוג (תג IntegrationTwo), כדי להעתיק אותם למסמך התוצאות.
 *
 * שימי לב: נוצרים חשבון בדיקה, רשימה והשוואה אמיתיים. בסוף נמחק החשבון.
 * מריצים ידנית בלבד: ./gradlew :app:connectedDebugAndroidTest
 */
@RunWith(AndroidJUnit4::class)
class IntegrationTwoTest {

    /** Firestore ו-Firebase Authentication האמיתיים של הפרויקט. */
    private val db = Firebase.firestore
    private val auth = AuthRepository(FirebaseAuthService())

    /** אותן שכבות שהמסכים משתמשים בהן כש-USE_FIRESTORE דולק. */
    private val source = FirestoreDataSource()
    private val users = UserRepository(source)
    private val lists = ListRepository(source)
    private val products = ProductRepository(source)
    private val items = ItemRepository(source)
    private val comparisons = ComparisonRepository(source)

    /** כתובת חדשה בכל הרצה, כדי שלא תהיה "כבר רשומה". */
    private val email = "integration2-${System.currentTimeMillis()}@example.com"

    /** תקציב הבדיקה בשקלים: מספיק גדול כדי שתהיה יתרה ברוב הרשתות. */
    private val budget = 100

    /** אחרי הבדיקה: מוחקים את חשבון הבדיקה, כדי לא להשאיר חשבונות מיותרים. */
    @After
    fun deleteTestAccount() = runBlocking {
        Firebase.auth.currentUser?.delete()?.await()
        Unit
    }

    /** כל הזרימה של אינטגרציה 2, צעד אחרי צעד. */
    @Test
    fun budgetComparisonMatchesHandCalculation() = runBlocking {
        // 1. הרשמה ופרופיל (מסכים 01–02)
        val user = auth.signUp("בדיקת אינטגרציה 2", email, "Test-12345").getOrThrow()
        users.createProfile(user.displayName, user.email).getOrThrow()

        // 2. רשימה חדשה (מסך 05), ומחכים שהטריגר בשרת יוסיף את המשתמשת כבעלים
        val list = lists.createList("אינטגרציה 2 - אפשר למחוק").getOrThrow()
        db.waitForPendingWrites().await()
        assertTrue("הטריגר onListCreated לא רץ", waitForMember(list.id, user.uid))

        // 3. מוצרים אמיתיים מהקטלוג (מסך 07): שלושה שנמכרים בכל הרשתות הזמינות (הסל המשותף),
        //    ואחד שחסר ברשת אחת לפחות, כדי לבדוק גם "פריטים חסרים"
        val chainsNow = source.getChains().filter { it.lastSuccessAt != null }.map { it.id }.toSet()
        val inAll = { p: Product -> chainsNow.all { it in p.prices } }
        val everywhere = listOf("חלב", "במבה", "קוטג", "שוקולד", "קפה").mapNotNull { query ->
            products.search(query).getOrThrow().firstOrNull(inAll)
        }.distinctBy { it.barcode }.take(3)
        assertEquals("לא נמצאו שלושה מוצרים שנמכרים בכל הרשתות", 3, everywhere.size)
        val partial = products.search("לחם").getOrThrow()
            .firstOrNull { it.prices.isNotEmpty() && !inAll(it) } ?: error("לא נמצא מוצר חסר")
        val picked = everywhere + partial
        val quantities = mutableMapOf<String, Int>()
        picked.forEachIndexed { index, product ->
            val item = items.addProduct(list.id, product).getOrThrow()
            // המוצר הראשון בכמות 2, כדי לבדוק גם כפל בכמות
            val quantity = if (index == 0) 2 else 1
            if (quantity != 1) items.changeQuantity(list.id, item, quantity).getOrThrow()
            quantities[product.barcode] = quantity
        }
        db.waitForPendingWrites().await()

        // 4. השוואה לפי תקציב בשרת (מסכים 11–12)
        val comparisonId = comparisons.startComparison(list.id, ComparisonMode.BUDGET, budget).getOrThrow()
        val comparison = comparisons.comparison(comparisonId).getOrThrow()
        assertNotNull("ההשוואה לא נשמרה", comparison)
        assertEquals(ComparisonStatus.DONE, comparison!!.status)
        val result = comparison.result ?: error("אין תוצאה בהשוואה")

        // 5. החישוב הידני, מאותם מחירים בדיוק (קוראים אותם שוב מהקטלוג)
        val prices = source.getProducts(picked.map { it.barcode }).associateBy { it.barcode }
        val available = source.getChains().filter { it.lastSuccessAt != null }.map { it.id }.toSet()
        val hand = handCalculation(picked.map { prices.getValue(it.barcode) }, quantities, available)
        logTable(picked, prices, quantities, available, hand, result.totals, result.budgetLeft)

        // 6. התוצאה של השרת = החישוב הידני
        assertEquals("מספר הפריטים בסל המשותף", hand.common.size, result.commonItems)
        assertEquals("הפריטים החסרים", hand.missing.toSet(), result.missingItems.map { it.barcode }.toSet())
        assertEquals("הרשתות בתוצאה", hand.totals.keys, result.totals.keys)
        hand.totals.forEach { (chain, agorot) ->
            assertEquals("העלות ב${chain.displayName}", agorot / 100.0, result.totals.getValue(chain), 0.001)
            assertEquals(
                "היתרה ב${chain.displayName}",
                (budget * 100 - agorot) / 100.0,
                result.budgetLeft!!.getValue(chain),
                0.001,
            )
        }
        if (hand.common.isNotEmpty()) {
            assertEquals("העלות של הרשת הזולה", hand.totals.values.min() / 100.0,
                result.totals.getValue(result.cheapestChain!!), 0.001)
        }

        // 7. ההשוואה האחרונה נשמרה גם ברשימה (מסך 08 מציג אותה)
        assertEquals(comparisonId, lists.getList(list.id).getOrThrow()?.lastComparisonId)
    }

    /** התוצאה של החישוב הידני: סל משותף, פריטים חסרים ועלות באגורות לכל רשת. */
    private data class Hand(val common: List<String>, val missing: List<String>, val totals: Map<ChainId, Long>)

    /**
     * החישוב הידני לפי פרק 3.4 באפיון, באגורות (מספרים שלמים) כדי שלא יהיו טעויות עיגול.
     * מוצר נכנס לסל המשותף רק אם יש לו מחיר בכל רשת זמינה.
     */
    private fun handCalculation(list: List<Product>, quantities: Map<String, Int>, available: Set<ChainId>): Hand {
        val (common, missing) = list.partition { product -> available.all { it in product.prices } }
        val totals = available.associateWith { chain ->
            common.sumOf { Math.round(it.prices.getValue(chain).price * 100) * quantities.getValue(it.barcode) }
        }
        return Hand(common.map { it.barcode }, missing.map { it.barcode }, totals)
    }

    /** כותבת ללוג טבלה של המוצרים, המחירים, העלות בשרת ובחישוב הידני, כדי להעתיק למסמך. */
    private fun logTable(
        picked: List<Product>,
        prices: Map<String, Product>,
        quantities: Map<String, Int>,
        available: Set<ChainId>,
        hand: Hand,
        serverTotals: Map<ChainId, Double>,
        serverLeft: Map<ChainId, Double>?,
    ) {
        Log.i(TAG, "available=${available.joinToString { it.id }} budget=$budget")
        picked.forEach { product ->
            val row = ChainId.entries.joinToString(" | ") { chain ->
                prices.getValue(product.barcode).prices[chain]?.price?.let { "%.2f".format(it) } ?: "-"
            }
            Log.i(TAG, "${product.barcode} | ${product.name} | x${quantities[product.barcode]} | $row")
        }
        hand.totals.forEach { (chain, agorot) ->
            Log.i(TAG, "${chain.id} hand=%.2f server=%.2f left=%.2f"
                .format(agorot / 100.0, serverTotals[chain], serverLeft?.get(chain)))
        }
        Log.i(TAG, "common=${hand.common.size} missing=${hand.missing}")
    }

    /** מחכה עד 15 שניות שהטריגר onListCreated יוסיף את המשתמשת כמשתתפת ברשימה. */
    private suspend fun waitForMember(listId: String, uid: String): Boolean {
        repeat(15) {
            val doc = db.document("shoppingLists/$listId/members/$uid")
                .get(com.google.firebase.firestore.Source.SERVER).await()
            if (doc.exists()) return true
            delay(1_000)
        }
        return false
    }

    private companion object {
        const val TAG = "IntegrationTwo"
    }
}
