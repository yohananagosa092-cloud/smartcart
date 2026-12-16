package com.smartcart.app.data.source

import com.smartcart.app.data.AppException
import com.smartcart.app.data.ErrorCode
import com.smartcart.app.data.model.Chain
import com.smartcart.app.data.model.Comparison
import com.smartcart.app.data.model.ComparisonMode
import com.smartcart.app.data.model.ComparisonStatus
import com.smartcart.app.data.model.InviteLink
import com.smartcart.app.data.model.ListItem
import com.smartcart.app.data.model.Member
import com.smartcart.app.data.model.Product
import com.smartcart.app.data.model.ShoppingList
import com.smartcart.app.data.model.User
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/**
 * מקור הנתונים: כל מה שהאפליקציה קוראת וכותבת ב-Firebase.
 * האפליקציה משתמשת ב-Firestore ובפונקציות ענן. מקור נתוני הדמה ([FakeDataSource]) משמש לבדיקות ולעבודה בלי אינטרנט.
 * פעולה שנכשלת זורקת AppException עם קוד השגיאה.
 */
interface DataSource {

    /** המזהה של המשתמשת המחוברת, או null אם אין משתמשת מחוברת. */
    fun currentUid(): String?

    // ---------- users ----------
    suspend fun getUser(uid: String): User?
    suspend fun saveUser(user: User)

    // ---------- shoppingLists ----------
    /** רשימות שהמשתמשת משתתפת בהן, מהחדשה לישנה (מסכים 05, 16). */
    suspend fun getListsForMember(uid: String): List<ShoppingList>

    /** הרשימות שהמשתמשת יצרה, מהחדשה לישנה (מסך 09). */
    suspend fun getListsOwnedBy(uid: String): List<ShoppingList>
    suspend fun getList(listId: String): ShoppingList?
    suspend fun createList(name: String, ownerUid: String): ShoppingList
    suspend fun renameList(listId: String, name: String)

    // ---------- items ----------
    suspend fun getItems(listId: String): List<ListItem>
    suspend fun addItem(listId: String, item: ListItem): ListItem

    /** הוספת מוצר מהקטלוג: אם הוא כבר ברשימה, הכמות שלו גדלה ב-1 במקום שתיווצר שורה נוספת. */
    suspend fun addCatalogItem(listId: String, item: ListItem): ListItem {
        val existing = getItems(listId).firstOrNull { it.barcode == item.barcode }
            ?: return addItem(listId, item)
        if (existing.quantity >= 999) throw AppException(ErrorCode.INVALID_QUANTITY)
        return existing.copy(quantity = existing.quantity + 1).also { updateItemQuantity(listId, it) }
    }
    suspend fun updateItem(listId: String, item: ListItem)

    /** שינוי שדה אחד בלבד, כדי שמשתתפות שעורכות במקביל לא ידרסו זו את זו. */
    suspend fun updateItemQuantity(listId: String, item: ListItem) = updateItem(listId, item)
    suspend fun updateItemNote(listId: String, item: ListItem) = updateItem(listId, item)
    suspend fun deleteItem(listId: String, itemId: String)

    // ---------- משימה 21: סנכרון בזמן אמת ----------
    // Flow הוא "צינור" של עדכונים: הוא שולח את המצב הנוכחי, ואחר כך גרסה חדשה בכל שינוי.
    // המימוש כאן שולח פעם אחת בלבד; מקור נתונים שיודע להאזין לשינויים מחליף אותו.

    /** הרשימה, ואחר כך גרסה חדשה שלה בכל שינוי (למשל שם חדש). */
    fun observeList(listId: String): Flow<ShoppingList?> = flow { emit(getList(listId)) }

    /** הפריטים ברשימה, ואחר כך הרשימה המעודכנת בכל הוספה, שינוי או מחיקה. */
    fun observeItems(listId: String): Flow<List<ListItem>> = flow { emit(getItems(listId)) }

    // ---------- members ----------
    suspend fun getMembers(listId: String): List<Member>

    // ---------- products, chains ----------
    /** עמוד אחד מהקטלוג לפי סדר א-ב, לעיון בלי חיפוש. [after] = המוצר האחרון בעמוד הקודם. */
    suspend fun catalog(after: Product?, limit: Int): List<Product> = emptyList()

    /** מוצרים שאחת המילים בשם שלהם מתחילה ב-[prefix]. */
    suspend fun searchProducts(prefix: String, limit: Int): List<Product>
    suspend fun getProducts(barcodes: List<String>): List<Product>
    suspend fun getChains(): List<Chain>

    // ---------- comparisons ----------
    /** יוצרת מסמך השוואה בסטטוס PENDING ומחזירה את המזהה שלו. */
    suspend fun createComparison(
        listId: String,
        requestedBy: String,
        mode: ComparisonMode,
        budget: Int?,
    ): String
    suspend fun getComparison(comparisonId: String): Comparison?

    /** משימה 40: ההשוואה, ואחר כך גרסה חדשה בכל פעם שהשרת מקדם שלב (מסך 12). */
    fun observeComparison(comparisonId: String): Flow<Comparison?> = flow { emit(getComparison(comparisonId)) }

    // ---------- inviteLinks ----------
    suspend fun getInviteLink(token: String): InviteLink?

    /** יצירה וביטול של קישור הזמנה לפי תפקיד: עריכה (EDITOR) או צפייה בלבד (VIEWER). */
    suspend fun invitation(listId: String, role: String): String = createInviteLink(listId)
    suspend fun revoke(listId: String, role: String): Boolean = cancelInviteLink(listId)

    /** הזמנות אישיות שמחכות לתשובה. קיים רק בנתוני הדמה; ב-Firebase מצטרפים דרך קישור. */
    suspend fun pendingInvitations(): List<InviteLink> = throw UnsupportedOperationException()
    suspend fun respondToPendingInvitation(token: String, accept: Boolean): String? = throw UnsupportedOperationException()

    // ---------- פונקציות הענן מסוג callable (פרק 14.1) ----------
    suspend fun compareBasket(listId: String, comparisonId: String): ComparisonStatus

    /** מחזירה את הקישור (url) לרשימה. */
    suspend fun createInviteLink(listId: String): String

    /** מחזירה את המזהה של הרשימה שהמשתמשת הצטרפה אליה. */
    suspend fun joinList(token: String): String
    suspend fun cancelInviteLink(listId: String): Boolean
    suspend fun removeMember(listId: String, memberUid: String): Boolean
    suspend fun deleteList(listId: String): Boolean
    suspend fun deleteAccount(): Boolean
}

/** המזהה של המשתמשת המחוברת; אם אין משתמשת מחוברת, נזרקת שגיאה NOT_SIGNED_IN. */
fun DataSource.requireUid(): String =
    currentUid() ?: throw AppException(ErrorCode.NOT_SIGNED_IN)
