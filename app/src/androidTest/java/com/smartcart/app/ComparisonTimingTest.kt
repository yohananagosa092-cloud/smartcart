package com.smartcart.app

import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.firestore
import com.smartcart.app.data.auth.AuthRepository
import com.smartcart.app.data.auth.FirebaseAuthService
import com.smartcart.app.data.model.ComparisonMode
import com.smartcart.app.data.model.ComparisonStatus
import com.smartcart.app.data.repository.ComparisonRepository
import com.smartcart.app.data.repository.ItemRepository
import com.smartcart.app.data.repository.ListRepository
import com.smartcart.app.data.repository.ProductRepository
import com.smartcart.app.data.repository.UserRepository
import com.smartcart.app.data.source.FirestoreDataSource
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * משימה 75: מדידת זמן החישוב של השוואת סל, מול Firebase האמיתי של הפרויקט (dev).
 *
 * יוצרת רשימה של עשרה מוצרים מהקטלוג האמיתי ומריצה עליה חמש השוואות, אחת אחרי השנייה.
 * לכל השוואה נמדדים שני זמנים:
 *  - זמן החישוב בשרת: השדה computeTimeMs שהפונקציה compareBasket כותבת במסמך ההשוואה;
 *  - הזמן הכולל באפליקציה: מיצירת מסמך ההשוואה ועד שהשרת סיים (כולל הרשת).
 * הזמנים נכתבים ללוג (תג ComparisonTiming), כדי להעתיק אותם לספר הפרויקט.
 *
 * שימי לב: נוצרים חשבון בדיקה, רשימה והשוואות אמיתיים. בסוף נמחק החשבון.
 * מריצים ידנית בלבד: ./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.smartcart.app.ComparisonTimingTest
 */
@RunWith(AndroidJUnit4::class)
class ComparisonTimingTest {

    /** אותן שכבות שהאפליקציה משתמשת בהן מול Firebase. */
    private val auth = AuthRepository(FirebaseAuthService())
    private val source = FirestoreDataSource()
    private val users = UserRepository(source)
    private val lists = ListRepository(source)
    private val products = ProductRepository(source)
    private val items = ItemRepository(source)
    private val comparisons = ComparisonRepository(source)

    /** כתובת חדשה בכל הרצה, כדי שלא תהיה "כבר רשומה". */
    private val email = "timing-${System.currentTimeMillis()}@example.com"

    /** אחרי הבדיקה: מוחקים את חשבון הבדיקה. */
    @After
    fun deleteTestAccount() = runBlocking {
        Firebase.auth.currentUser?.delete()?.await()
        Unit
    }

    /** חמש השוואות על רשימה של עשרה מוצרים, עם מדידת הזמנים של כל אחת. */
    @Test
    fun measureComparisonTime() = runBlocking {
        // 1. חשבון, פרופיל ורשימה
        val user = auth.signUp("מדידת זמן", email, "Test-12345").getOrThrow()
        users.createProfile(user.displayName, user.email).getOrThrow()
        val list = lists.createList("מדידת זמן - אפשר למחוק").getOrThrow()

        // 2. עשרה מוצרים שונים מהקטלוג האמיתי: הראשון שיש לו מחיר בכל חיפוש
        val queries = listOf("חלב", "במבה", "קוטג", "שוקולד", "קפה", "אורז", "פסטה", "שמן", "סוכר", "טונה")
        val picked = queries.mapNotNull { query ->
            products.search(query).getOrThrow().firstOrNull { it.prices.isNotEmpty() }
        }.distinctBy { it.barcode }
        picked.forEach { items.addProduct(list.id, it).getOrThrow() }
        Firebase.firestore.waitForPendingWrites().await()
        assertEquals("לא נמצאו עשרה מוצרים שונים", 10, picked.size)

        // 3. חמש השוואות, אחת אחרי השנייה
        val serverTimes = mutableListOf<Long>()
        val totalTimes = mutableListOf<Long>()
        repeat(RUNS) { run ->
            val start = SystemClock.elapsedRealtime()
            val id = comparisons.startComparison(list.id, ComparisonMode.LIST).getOrThrow()
            val total = SystemClock.elapsedRealtime() - start
            val comparison = comparisons.comparison(id).getOrThrow()!!
            assertEquals(ComparisonStatus.DONE, comparison.status)
            val server = comparison.computeTimeMs ?: error("השרת לא כתב computeTimeMs")
            serverTimes += server
            totalTimes += total
            Log.i(TAG, "run=${run + 1} items=${picked.size} server=${server}ms total=${total}ms")
        }

        // 4. סיכום: הקטן, הממוצע והגדול
        Log.i(TAG, "server min=${serverTimes.min()} avg=${serverTimes.average().toLong()} max=${serverTimes.max()}")
        Log.i(TAG, "total min=${totalTimes.min()} avg=${totalTimes.average().toLong()} max=${totalTimes.max()}")
        assertTrue(serverTimes.all { it >= 0 })
    }

    private companion object {
        /** כמה השוואות מריצים. */
        const val RUNS = 5
        const val TAG = "ComparisonTiming"
    }
}
