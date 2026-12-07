package com.smartcart.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.firestore
import com.smartcart.app.data.auth.AuthRepository
import com.smartcart.app.data.auth.FirebaseAuthService
import com.smartcart.app.data.repository.ItemRepository
import com.smartcart.app.data.repository.ListRepository
import com.smartcart.app.data.repository.ProductRepository
import com.smartcart.app.data.repository.UserRepository
import com.smartcart.app.data.source.FakeDataSource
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
 * בדיקת אינטגרציה 1 (משימה 31) על טלפון, מול Firebase האמיתי של הפרויקט (dev):
 * הרשמה ← פרופיל ← רשימה חדשה ← חיפוש בקטלוג ← הוספת מוצר.
 * היא עוברת דרך אותן שכבות שהמסכים ישתמשו בהן, ובודקת בשרת (לא בזיכרון של הטלפון)
 * שכללי האבטחה קיבלו כל כתיבה, ושהטריגרים של הודיה רצו.
 *
 * שימי לב: היא יוצרת בפרויקט חשבון בדיקה ורשימה אמיתיים. בסוף נמחקים החשבון והפריט;
 * הרשימה והפרופיל נשארים, כי לפי הכללים רק פונקציות בשרת מוחקות אותם.
 * מריצים ידנית בלבד: ./gradlew :app:connectedDebugAndroidTest
 */
@RunWith(AndroidJUnit4::class)
class IntegrationOneTest {

    /** Firestore ו-Firebase Authentication האמיתיים של הפרויקט. */
    private val db = Firebase.firestore
    private val auth = AuthRepository(FirebaseAuthService())

    /** אותן שכבות שהאפליקציה משתמשת בהן כש-USE_FIRESTORE דולק. */
    private val source = FirestoreDataSource(demo = FakeDataSource(delayMs = 0))
    private val users = UserRepository(source)
    private val lists = ListRepository(source)
    private val products = ProductRepository(source)
    private val items = ItemRepository(source)

    /** כתובת חדשה בכל הרצה, כדי שלא תהיה "כבר רשומה". */
    private val email = "integration-${System.currentTimeMillis()}@example.com"

    /** אחרי הבדיקה: מוחקים את חשבון הבדיקה, כדי לא להשאיר חשבונות מיותרים. */
    @After
    fun deleteTestAccount() = runBlocking {
        Firebase.auth.currentUser?.delete()?.await()
        Unit
    }

    /** כל הזרימה של אינטגרציה 1, צעד אחרי צעד. */
    @Test
    fun signUpCreateListAndAddAProductFromTheCatalog() = runBlocking {
        // 1. הרשמה (מסך 01): נוצר חשבון ב-Firebase Authentication
        val user = auth.signUp("בדיקת אינטגרציה", email, "Test-12345").getOrThrow()

        // 2. פרופיל (מסכים 02/04): נוצר הדף users/{uid}, וכללי האבטחה מקבלים אותו
        users.createProfile(user.displayName, user.email).getOrThrow()
        db.waitForPendingWrites().await()
        val profile = db.collection("users").document(user.uid).get(Source.SERVER).await()
        assertTrue("הפרופיל לא נשמר בשרת", profile.exists())

        // 3. רשימה חדשה (מסך 05): הכללים מקבלים אותה, והטריגר onListCreated יוצר משתתפת OWNER
        val list = lists.createList("בדיקת אינטגרציה - אפשר למחוק").getOrThrow()
        db.waitForPendingWrites().await()
        val listDoc = db.collection("shoppingLists").document(list.id).get(Source.SERVER).await()
        assertTrue("הרשימה לא נשמרה בשרת", listDoc.exists())
        val ownerMember = waitForServerDoc("shoppingLists/${list.id}/members/${user.uid}")
        assertEquals("OWNER", ownerMember?.getString("role"))

        // 4. "הרשימות שלי" ובית: השאילתות עם orderBy צריכות את האינדקסים, אחרת יש שגיאה
        assertEquals(list.id, lists.myLists().getOrThrow().first().id)
        assertEquals(list.id, lists.ownedLists().getOrThrow().first().id)

        // 5. חיפוש בקטלוג האמיתי (מסך 07): ingestPrices מילאה את products
        val milk = products.search("חלב").getOrThrow()
        assertTrue("החיפוש לא מצא מוצרים בקטלוג", milk.isNotEmpty())
        assertTrue("למוצר אין מחירים", milk.first().prices.isNotEmpty())

        // 6. הוספה לרשימה: הכללים מקבלים את הפריט, והטריגר onItemWritten מעדכן את itemCount
        val item = items.addProduct(list.id, milk.first()).getOrThrow()
        db.waitForPendingWrites().await()
        val itemDoc = db.document("shoppingLists/${list.id}/items/${item.id}").get(Source.SERVER).await()
        assertTrue("הפריט לא נשמר בשרת", itemDoc.exists())
        assertEquals(1L, waitForItemCount(list.id, expected = 1L))

        // ניקוי: מוחקים את הפריט (מותר לכל משתתפת)
        items.removeItem(list.id, item.id).getOrThrow()
        db.waitForPendingWrites().await()
        assertNotNull(list.id)
    }

    /** מחכה עד 15 שניות שדף ייווצר בשרת (טריגר בענן רץ כמה שניות אחרי הכתיבה). */
    private suspend fun waitForServerDoc(path: String): com.google.firebase.firestore.DocumentSnapshot? {
        repeat(15) {
            val doc = db.document(path).get(Source.SERVER).await()
            if (doc.exists()) return doc
            delay(1_000)
        }
        return null
    }

    /** מחכה עד 15 שניות ש-onItemWritten יעדכן את מספר הפריטים ברשימה. */
    private suspend fun waitForItemCount(listId: String, expected: Long): Long? {
        var count: Long? = null
        repeat(15) {
            count = db.document("shoppingLists/$listId").get(Source.SERVER).await().getLong("itemCount")
            if (count == expected) return count
            delay(1_000)
        }
        return count
    }
}
