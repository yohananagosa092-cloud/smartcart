package com.smartcart.app.data.source

import android.util.Log
import com.google.android.gms.tasks.Task
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.firestore
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.functions.FirebaseFunctionsException
import com.google.firebase.functions.functions
import com.smartcart.app.data.AppException
import com.smartcart.app.data.ErrorCode
import com.smartcart.app.data.model.Chain
import com.smartcart.app.data.model.ChainId
import com.smartcart.app.data.model.Comparison
import com.smartcart.app.data.model.ComparisonMode
import com.smartcart.app.data.model.ComparisonStatus
import com.smartcart.app.data.model.InviteLink
import com.smartcart.app.data.model.ListItem
import com.smartcart.app.data.model.Member
import com.smartcart.app.data.model.Product
import com.smartcart.app.data.model.Role
import com.smartcart.app.data.model.ShoppingList
import com.smartcart.app.data.model.User
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

/**
 * מקור נתונים שעובד מול Firestore (משימה 18): הרשימות והפריטים נשמרים באמת ב-Firebase.
 * מאינטגרציה 1 (משימה 31) גם הפרופיל (users), קטלוג המוצרים (products) והרשתות (chains).
 */
class FirestoreDataSource(
    private val db: FirebaseFirestore = Firebase.firestore,
    private val auth: FirebaseAuth = Firebase.auth,
    /** משימה 40: הפונקציות בשרת. הן רצות באזור europe-west1 (בלגיה), כמו שהוגדר בשרת. */
    private val functions: FirebaseFunctions = Firebase.functions("europe-west1"),
) : DataSource {

    /** התיקייה של כל הרשימות ב-Firestore. */
    private val lists = db.collection("shoppingLists")

    // ---------- פונקציות השרת לשיתוף ולמחיקה ----------

    /** מחיקת רשימה עם כל הפריטים והמשתתפות שלה. השרת מאשר רק לבעלת הרשימה. */
    override suspend fun deleteList(listId: String): Boolean =
        call("deleteList", "listId" to listId)["deleted"] == true

    /** המשתתפות ברשימה והתפקיד של כל אחת (מסכים 10, 18). */
    override suspend fun getMembers(listId: String): List<Member> =
        lists.document(listId).collection("members").get().await().documents.mapNotNull { doc ->
            val role = Role.entries.firstOrNull { it.name == doc.getString("role") }
                ?: return@mapNotNull null
            Member(doc.id, role, doc.getString("displayName").orEmpty(),
                doc.getString("email").orEmpty(), doc.millis("joinedAt"))
        }

    /** שינוי הכמות בלבד, כדי לא לדרוס הערה שמשתתפת אחרת כתבה באותו זמן. */
    override suspend fun updateItemQuantity(listId: String, item: ListItem) {
        items(listId).document(item.id)
            .update("quantity", item.quantity, "updatedAt", FieldValue.serverTimestamp()).awaitOrOffline("updateItemQuantity")
    }

    /** שינוי ההערה בלבד, כדי לא לדרוס כמות שמשתתפת אחרת שינתה באותו זמן. */
    override suspend fun updateItemNote(listId: String, item: ListItem) {
        items(listId).document(item.id)
            .update("note", item.note, "updatedAt", FieldValue.serverTimestamp()).awaitOrOffline("updateItemNote")
    }

    /** עמוד אחד מהקטלוג לפי סדר א-ב, לעיון בלי חיפוש (מסך 09). */
    override suspend fun catalog(after: Product?, limit: Int): List<Product> {
        val ordered = products.orderBy("name").orderBy(FieldPath.documentId())
        val page = if (after == null) ordered else ordered.startAfter(after.name, after.barcode)
        return page.limit(limit.toLong()).get().await().documents.mapNotNull { doc ->
            doc.data?.let { productFromData(doc.id, it, ::timestampMillis) }
        }
    }

    /** קריאה לפונקציה בשרת. שגיאה מהשרת הופכת לקוד שגיאה שהמסכים מכירים. */
    private suspend fun call(name: String, vararg fields: Pair<String, String>): Map<*, *> = try {
        functions.getHttpsCallable(name).call(mapOf(*fields)).await().data as Map<*, *>
    } catch (failure: FirebaseFunctionsException) {
        throw failure.toAppException()
    }

    /** פרטי קישור הזמנה, להצגה לפני ההצטרפות (מסך 16). */
    override suspend fun getInviteLink(token: String): InviteLink? {
        val doc = db.collection("inviteLinks").document(token).get().await()
        return InviteLink(token, doc.getString("listId") ?: return null, doc.getString("listName").orEmpty(),
            doc.getString("ownerName").orEmpty(), doc.getLong("itemCount")?.toInt() ?: 0,
            (doc.get("memberNames") as? List<*>)?.filterIsInstance<String>().orEmpty(), doc.millis("createdAt"),
            doc.getBoolean("active") == true, if (doc.getString("role") == "VIEWER") Role.VIEWER else Role.EDITOR)
    }

    /** יצירת קישור הזמנה. [role]: עריכה (EDITOR) או צפייה בלבד (VIEWER) (מסך 15). */
    override suspend fun invitation(listId: String, role: String) =
        call("createInviteLink", "listId" to listId, "role" to role)["url"] as String

    /** ביטול קישור ההזמנה של התפקיד הזה. */
    override suspend fun revoke(listId: String, role: String) =
        call("cancelInviteLink", "listId" to listId, "role" to role)["cancelled"] == true
    override suspend fun createInviteLink(listId: String) = invitation(listId, "EDITOR")
    override suspend fun cancelInviteLink(listId: String) = revoke(listId, "EDITOR")

    /** הצטרפות לרשימה דרך קישור. מחזירה את מזהה הרשימה (מסך 16). */
    override suspend fun joinList(token: String) = call("joinList", "token" to token)["listId"] as String

    /** הסרת משתתפת מהרשימה, לבעלת הרשימה בלבד (מסך 18). */
    override suspend fun removeMember(listId: String, memberUid: String) =
        call("removeMember", "listId" to listId, "memberUid" to memberUid)["removed"] == true

    /** מחיקת חשבון: הפונקציה בשרת עוד לא קיימת. */
    override suspend fun deleteAccount(): Boolean = throw UnsupportedOperationException("Account deletion unavailable")

    /** המשתמשת המחוברת ב-Firebase Authentication (משימה 12). */
    override fun currentUid(): String? = auth.currentUser?.uid

    // ---------- אינטגרציה 1: משתמשות, קטלוג ורשתות ----------

    /** התיקיות של המשתמשות, המוצרים והרשתות ב-Firestore. */
    private val users = db.collection("users")
    private val products = db.collection("products")
    private val chains = db.collection("chains")

    /** הפרופיל של משתמשת (דף users/{uid}), או null אם עוד לא נוצר. */
    override suspend fun getUser(uid: String): User? {
        val doc = users.document(uid).get().await()
        return doc.data?.let { userFromData(uid, it, ::timestampMillis) }
    }

    /**
     * שמירת הפרופיל. בפעם הראשונה (אחרי אימות הדוא״ל) יוצרים את הדף עם כל השדות.
     * אחר כך משנים רק את השם: כללי האבטחה אוסרים על האפליקציה לשנות email ו-comparisonCount.
     */
    override suspend fun saveUser(user: User) {
        val doc = users.document(user.uid)
        if (doc.get().await().exists()) {
            doc.update("displayName", user.displayName).awaitOrOffline("updateUser")
        } else {
            doc.set(newUserData(user, FieldValue.serverTimestamp())).awaitOrOffline("createUser")
        }
    }

    /**
     * חיפוש בקטלוג (מסך 09): מוצרים שאחת המילים בשם שלהם מתחילה ב-[prefix].
     * ingestPrices שומרת בכל מוצר את כל התחיליות של המילים בשם (searchPrefixes),
     * ולכן מספיק לשאול "איזה מוצרים מכילים את התחילית הזאת".
     */
    override suspend fun searchProducts(prefix: String, limit: Int): List<Product> =
        products.whereArrayContains("searchPrefixes", prefix.lowercase())
            .limit(limit.toLong())
            .get()
            .await()
            .documents
            .mapNotNull { doc -> doc.data?.let { productFromData(doc.id, it, ::timestampMillis) } }

    /**
     * המוצרים לפי ברקודים (להשוואה). Firestore מקבל עד 30 מזהים בשאילתה אחת,
     * ולכן שואלים בקבוצות של 30. ברקוד שאין לו מוצר בקטלוג פשוט לא חוזר.
     */
    override suspend fun getProducts(barcodes: List<String>): List<Product> =
        barcodes.distinct().chunked(MAX_IDS_PER_QUERY).flatMap { chunk ->
            products.whereIn(FieldPath.documentId(), chunk)
                .get()
                .await()
                .documents
                .mapNotNull { doc -> doc.data?.let { productFromData(doc.id, it, ::timestampMillis) } }
        }

    /** חמש הרשתות ומצב קליטת המחירים האחרונה שלהן (מסכים 12, 16). */
    override suspend fun getChains(): List<Chain> =
        chains.get()
            .await()
            .documents
            .mapNotNull { doc -> doc.data?.let { chainFromData(doc.id, it, ::timestampMillis) } }

    /** תאריך מ-Firestore (Timestamp) ← מילישניות. ערך שאינו תאריך מחזיר null. */
    private fun timestampMillis(value: Any?): Long? = (value as? Timestamp)?.toDate()?.time

    // ---------- שלב 2: קריאת רשימות ----------

    /**
     * כל הרשימות שהמשתמשת משתתפת בהן, מהחדשה לישנה (מסכים 05, 16).
     * האפליקציה "שואלת" את Firebase פעם אחת ומקבלת תשובה אחת.
     */
    override suspend fun getListsForMember(uid: String): List<ShoppingList> =
        lists.whereArrayContains("memberUids", uid)                 // רק רשימות שהמזהה שלי ברשימת המשתתפות שלהן
            .orderBy("updatedAt", Query.Direction.DESCENDING)        // מסדרים מהרשימה שעודכנה אחרונה
            .get()                                                   // שולחים את הבקשה ל-Firebase
            .await()                                                 // מחכים לתשובה ברקע, בלי שהמסך ייתקע
            .documents
            .mapNotNull { it.toShoppingList() }                      // כל דף שחזר הופך לאובייקט ShoppingList

    /** הרשימות שהמשתמשת יצרה, מהחדשה לישנה (מסך 09). */
    override suspend fun getListsOwnedBy(uid: String): List<ShoppingList> =
        lists.whereEqualTo("ownerUid", uid)
            .orderBy("updatedAt", Query.Direction.DESCENDING)
            .get()
            .await()
            .documents
            .mapNotNull { it.toShoppingList() }

    /** רשימה אחת לפי המזהה שלה, או null אם היא לא קיימת. */
    override suspend fun getList(listId: String): ShoppingList? =
        lists.document(listId).get().await().toShoppingList()

    // ---------- שלב 3: יצירת רשימה ושינוי שם ----------

    /** יצירת רשימה חדשה (מסך 06). בעלת הרשימה היא גם המשתתפת הראשונה. */
    override suspend fun createList(name: String, ownerUid: String): ShoppingList {
        val doc = lists.document() // 1. דף חדש בתיקייה shoppingLists, עם מזהה אקראי
        doc.set( // 2. כותבים בדף את פרטי הרשימה
            mapOf(
                "name" to name,
                "ownerUid" to ownerUid,                       // מי יצרה
                "memberUids" to listOf(ownerUid),             // מי משתתפת (בהתחלה רק היא)
                "inviteToken" to null,
                "itemCount" to 0,
                "createdAt" to FieldValue.serverTimestamp(),  // השעה של השרת, אותה שעה לכל הטלפונים
                "updatedAt" to FieldValue.serverTimestamp(),
                "lastComparisonId" to null,
                "lastCheapestChain" to null,
                "lastCheapestTotal" to null,
                "lastBudget" to null,
            ),
        ).awaitOrOffline("createList") // 3. נשמר בטלפון מיד, ונשלח לשרת כשיש אינטרנט

        val now = System.currentTimeMillis()
        return ShoppingList( // 4. מחזירים למסך את הרשימה החדשה
            id = doc.id,
            name = name,
            ownerUid = ownerUid,
            memberUids = listOf(ownerUid),
            createdAt = now,
            updatedAt = now,
        )
    }

    /** שינוי שם הרשימה. כללי האבטחה בשרת מאשרים את זה רק לבעלת הרשימה. */
    override suspend fun renameList(listId: String, name: String) {
        lists.document(listId)
            .update(mapOf("name" to name, "updatedAt" to FieldValue.serverTimestamp()))
            .awaitOrOffline("renameList")
    }

    // ---------- שלב 4: פריטים ----------

    /** התיקייה של הפריטים בתוך רשימה אחת: shoppingLists/{listId}/items */
    private fun items(listId: String) = lists.document(listId).collection("items")

    /** כל הפריטים ברשימה, לפי סדר ההוספה (מסך 08). */
    override suspend fun getItems(listId: String): List<ListItem> =
        items(listId)
            .orderBy("addedAt")
            .get()
            .await()
            .documents
            .mapNotNull { it.toListItem() }

    /** הוספת פריט חדש לרשימה (מסך 07). מחזירה את הפריט עם המזהה החדש שלו. */
    override suspend fun addItem(listId: String, item: ListItem): ListItem {
        val doc = items(listId).document() // דף חדש עם מזהה אקראי
        doc.set(
            mapOf(
                "barcode" to item.barcode,
                "name" to item.name,
                "quantity" to item.quantity,
                "note" to item.note,
                "addedBy" to item.addedBy,
                "addedAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
        ).awaitOrOffline("addItem")
        return item.copy(id = doc.id)
    }

    /** שינוי כמות או הערה של פריט (מסך 08). */
    override suspend fun updateItem(listId: String, item: ListItem) {
        items(listId).document(item.id)
            .update(
                mapOf(
                    "quantity" to item.quantity,
                    "note" to item.note,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            ).awaitOrOffline("updateItem")
    }

    /** מחיקת פריט מהרשימה (מסך 08). */
    override suspend fun deleteItem(listId: String, itemId: String) {
        items(listId).document(itemId).delete().awaitOrOffline("deleteItem")
    }

    // ---------- משימה 21: סנכרון בזמן אמת ----------
    // משימה 18 "שואלת" את Firebase ומקבלת תשובה פעם אחת (כמו להתקשר ולשאול).
    // משימה 21 "מאזינה": Firebase שולח את המצב עכשיו, ושוב בכל פעם שמישהי משנה משהו,
    // גם מטלפון אחר (כמו קבוצת וואטסאפ: כל הודעה חדשה מגיעה לבד).

    /** מאזינה לרשימה עצמה, למשל לשינוי שם. */
    override fun observeList(listId: String): Flow<ShoppingList?> = callbackFlow { // 1. "צינור" (Flow) שעדכונים זורמים בו
        val registration = lists.document(listId)
            .addSnapshotListener { snapshot, error -> // 2. "תודיעי לי על כל שינוי בדף של הרשימה"
                if (error != null) {
                    close(error.toAccessError()) // שגיאה (למשל אין הרשאה) סוגרת את הצינור, והמסך מקבל אותה
                    return@addSnapshotListener
                }
                trySend(snapshot?.toShoppingList()) // 3. כל עדכון נשלח לצינור
            }
        awaitClose { registration.remove() } // 4. כשהמסך נסגר מפסיקים להאזין, כדי לא לבזבז סוללה
    }

    /**
     * משימה 59: כש-Firebase חוסם האזנה (PERMISSION_DENIED), זה אומר שהמשתמשת כבר לא משתתפת ברשימה:
     * בעלת הרשימה הסירה אותה, או מחקה את הרשימה. השגיאה הופכת ל-NOT_MEMBER, והמסך נסגר עם הודעה.
     * כל שגיאה אחרת (למשל רשת) נשארת כמו שהיא.
     */
    private fun FirebaseFirestoreException.toAccessError(): Exception =
        if (code == FirebaseFirestoreException.Code.PERMISSION_DENIED) AppException(ErrorCode.NOT_MEMBER) else this

    /** מאזינה לפריטים: כל הוספה, שינוי כמות או מחיקה שולחים את רשימת הפריטים המעודכנת. */
    override fun observeItems(listId: String): Flow<List<ListItem>> = callbackFlow { // 1. "צינור" של עדכונים
        val registration = items(listId).orderBy("addedAt")
            .addSnapshotListener { snapshot, error -> // 2. "תודיעי לי על כל שינוי בתיקיית הפריטים"
                if (error != null) {
                    close(error.toAccessError())
                    return@addSnapshotListener
                }
                trySend(snapshot?.documents?.mapNotNull { it.toListItem() }.orEmpty()) // 3. הרשימה החדשה נשלחת לצינור
            }
        awaitClose { registration.remove() } // 4. כשהמסך נסגר מפסיקים להאזין
    }

    // ---------- משימה 40: השוואה אמיתית מול השרת ----------

    /** התיקייה של ההשוואות ב-Firestore. */
    private val comparisons = db.collection("comparisons")

    /**
     * יוצרת מסמך השוואה חדש במצב "ממתינה" ומחזירה את המזהה שלו.
     * הפונקציה בשרת קוראת את המסמך הזה, ולכן כאן מחכים שהוא באמת יגיע לשרת.
     */
    override suspend fun createComparison(
        listId: String,
        requestedBy: String,
        mode: ComparisonMode,
        budget: Int?,
    ): String {
        val doc = comparisons.document() // 1. דף חדש בתיקייה comparisons, עם מזהה אקראי
        doc.set( // 2. כותבים בדף את פרטי הבקשה
            mapOf(
                "listId" to listId,                          // איזו רשימה משווים
                "requestedBy" to requestedBy,                // מי ביקשה
                "mode" to mode.name,                         // לפי רשימה או לפי תקציב
                "budget" to budget,                          // התקציב, או ריק בהשוואה לפי רשימה
                "status" to "PENDING",                       // ממתינה: השרת עוד לא התחיל
                "step" to 0,                                 // עוד אין שלב
                "result" to null,                            // עוד אין תוצאה
                "error" to null,
                "computeTimeMs" to null,
                "createdAt" to FieldValue.serverTimestamp(),
            ),
        ).await() // 3. מחכים לשרת: בלי המסמך השרת לא יכול לחשב
        return doc.id // 4. המזהה, כדי לקרוא לשרת ולהאזין לשלבים
    }

    /**
     * קוראת לפונקציה compareBasket בשרת: "תחשבי את ההשוואה הזאת".
     * מחזירה DONE כשהחישוב הסתיים. אם השרת מסרב, נזרקת שגיאה עם הסיבה שלו.
     */
    override suspend fun compareBasket(listId: String, comparisonId: String): ComparisonStatus {
        try {
            functions.getHttpsCallable("compareBasket") // 1. "הטלפון" לפונקציה בשרת
                .call(mapOf("listId" to listId, "comparisonId" to comparisonId)) // 2. שולחים איזו רשימה ואיזה טופס
                .await() // 3. מחכים עד שהשרת מסיים לחשב
            return ComparisonStatus.DONE
        } catch (e: FirebaseFunctionsException) {
            throw e.toAppException() // 4. השרת סירב: מתרגמים את הסיבה שלו לקוד שהמסכים מכירים
        }
    }

    /** השוואה אחת לפי המזהה שלה (מסך 13), או null אם היא לא קיימת. */
    override suspend fun getComparison(comparisonId: String): Comparison? {
        val doc = comparisons.document(comparisonId).get().await()
        return doc.data?.let { comparisonFromData(doc.id, it, ::timestampMillis) }
    }

    /**
     * מאזינה למסמך ההשוואה (מסך 12): בכל פעם שהשרת מקדם שלב (1, 2, 3, 4),
     * ובסוף כשהוא כותב "הסתיים" או "נכשל", הגרסה החדשה נשלחת לצינור.
     */
    override fun observeComparison(comparisonId: String): Flow<Comparison?> = callbackFlow { // 1. "צינור" של עדכונים
        val registration = comparisons.document(comparisonId)
            .addSnapshotListener { snapshot, error -> // 2. "תודיעי לי על כל שינוי בטופס הזה"
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                trySend(snapshot?.data?.let { comparisonFromData(snapshot.id, it, ::timestampMillis) }) // 3. המצב החדש נשלח לצינור
            }
        awaitClose { registration.remove() } // 4. כשהמסך נסגר מפסיקים להאזין
    }

    /**
     * השרת שולח את סיבת הסירוב בשדה reason, למשל LIST_EMPTY (רשימה ריקה).
     * סיבה שהאפליקציה מכירה הופכת לקוד שגיאה שלנו; אחרת השגיאה המקורית נשארת.
     */
    private fun FirebaseFunctionsException.toAppException(): Exception {
        val reason = (details as? Map<*, *>)?.get("reason") as? String
        val code = ErrorCode.entries.firstOrNull { it.name == reason }
        return if (code != null) AppException(code) else this
    }

    /**
     * כתיבה שעובדת גם בלי אינטרנט: Firestore שומר את השינוי בטלפון מיד, ושולח אותו כשיש חיבור.
     * מחכים לאישור מהשרת עד [ONLINE_WAIT_MS]. אם השרת דחה, השגיאה מגיעה למסך;
     * אם אין תשובה (אין אינטרנט), ממשיכים, והשינוי יישלח לבד אחר כך.
     */
    private suspend fun Task<Void>.awaitOrOffline(action: String) {
        addOnFailureListener { Log.w(TAG, "$action failed", it) }
        withTimeoutOrNull(ONLINE_WAIT_MS) { await() }
    }

    // ---------- המרה מדף ב-Firestore לאובייקט שלנו ----------

    /** הופכת דף של רשימה ב-Firestore לאובייקט ShoppingList. דף ריק או חסר שם מחזיר null. */
    private fun DocumentSnapshot.toShoppingList(): ShoppingList? {
        val name = getString("name") ?: return null
        return ShoppingList(
            id = id,
            name = name,
            ownerUid = getString("ownerUid").orEmpty(),
            memberUids = (get("memberUids") as? List<*>)?.filterIsInstance<String>().orEmpty(),
            inviteToken = getString("inviteToken"),
            itemCount = getLong("itemCount")?.toInt() ?: 0,
            createdAt = millis("createdAt"),
            updatedAt = millis("updatedAt"),
            lastComparisonId = getString("lastComparisonId"),
            lastCheapestChain = getString("lastCheapestChain")?.let { ChainId.fromId(it) },
            lastCheapestTotal = getDouble("lastCheapestTotal"),
            lastBudget = getLong("lastBudget")?.toInt(),
        )
    }

    /** הופכת דף של פריט ב-Firestore לאובייקט ListItem. דף בלי ברקוד או שם מחזיר null. */
    private fun DocumentSnapshot.toListItem(): ListItem? {
        val barcode = getString("barcode") ?: return null
        val name = getString("name") ?: return null
        return ListItem(
            id = id,
            barcode = barcode,
            name = name,
            quantity = getLong("quantity")?.toInt() ?: 1,
            note = getString("note").orEmpty(),
            addedBy = getString("addedBy").orEmpty(),
            addedAt = millis("addedAt"),
            updatedAt = millis("updatedAt"),
        )
    }

    /**
     * תאריך מתוך הדף, במילישניות. כשאין חיבור, השרת עוד לא קבע את הזמן,
     * ולכן משתמשים בהערכה של הטלפון (ESTIMATE).
     */
    private fun DocumentSnapshot.millis(field: String): Long =
        getTimestamp(field, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.time ?: 0L

    private companion object {
        const val TAG = "FirestoreDataSource"

        /** כמה זמן מחכים לאישור מהשרת לפני שממשיכים במצב לא מקוון. */
        const val ONLINE_WAIT_MS = 2_000L

        /** המספר המרבי של מזהים בשאילתת whereIn אחת ב-Firestore. */
        const val MAX_IDS_PER_QUERY = 30
    }
}
