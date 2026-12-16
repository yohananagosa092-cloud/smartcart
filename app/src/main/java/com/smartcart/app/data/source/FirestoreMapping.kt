package com.smartcart.app.data.source

import com.smartcart.app.data.model.Chain
import com.smartcart.app.data.model.ChainId
import com.smartcart.app.data.model.ChainPrice
import com.smartcart.app.data.model.Comparison
import com.smartcart.app.data.model.ComparisonMode
import com.smartcart.app.data.model.ComparisonResult
import com.smartcart.app.data.model.ComparisonStatus
import com.smartcart.app.data.model.IngestStatus
import com.smartcart.app.data.model.MissingItem
import com.smartcart.app.data.model.Product
import com.smartcart.app.data.model.PricedItem
import com.smartcart.app.data.model.User

// המרה מהנתונים של דף ב-Firestore (Map של שם שדה ← ערך) לאובייקטים של האפליקציה.
// הפונקציות כאן לא תלויות ב-Firebase, ולכן אפשר לבדוק אותן בבדיקות יחידה רגילות.
// [toMillis] הופכת ערך של תאריך (ב-Firestore זה Timestamp) למילישניות.

/** דף users/{uid} ← משתמשת. דף בלי שם או כתובת מחזיר null. */
fun userFromData(uid: String, data: Map<String, Any?>, toMillis: (Any?) -> Long?): User? {
    val email = data["email"] as? String ?: return null
    val displayName = data["displayName"] as? String ?: return null
    return User(
        uid = uid,
        email = email,
        displayName = displayName,
        createdAt = toMillis(data["createdAt"]) ?: 0L,
        comparisonCount = (data["comparisonCount"] as? Number)?.toInt() ?: 0,
    )
}

/** משתמשת ← השדות שהאפליקציה כותבת ביצירת דף users/{uid} (לפי כללי האבטחה של משימה 28). */
fun newUserData(user: User, serverTime: Any): Map<String, Any> = mapOf(
    "email" to user.email,
    "displayName" to user.displayName,
    "createdAt" to serverTime,   // השעה של השרת, ולא של הטלפון
    "comparisonCount" to 0,      // הכללים מתירים ביצירה רק 0; אחר כך רק compareBasket מעדכנת
)

/**
 * דף products/{barcode} ← מוצר. דף בלי שם מחזיר null.
 * רשת שהמזהה שלה לא מוכר, או מחיר בלי מספר, לא נכנסים ל-prices.
 */
fun productFromData(barcode: String, data: Map<String, Any?>, toMillis: (Any?) -> Long?): Product? {
    val name = data["name"] as? String ?: return null
    val prices = (data["prices"] as? Map<*, *>).orEmpty().mapNotNull { (key, value) ->
        val chain = (key as? String)?.let { ChainId.fromId(it) } ?: return@mapNotNull null
        val fields = value as? Map<*, *> ?: return@mapNotNull null
        val price = (fields["price"] as? Number)?.toDouble() ?: return@mapNotNull null
        chain to ChainPrice(price = price, updatedAt = toMillis(fields["updatedAt"]) ?: 0L)
    }.toMap()
    return Product(
        barcode = barcode,
        name = name,
        brand = data["brand"] as? String ?: "",
        unitDescription = data["unitDescription"] as? String ?: "",
        prices = prices,
    )
}

/** דף chains/{chainId} ← רשת. מזהה רשת לא מוכר מחזיר null. */
fun chainFromData(chainId: String, data: Map<String, Any?>, toMillis: (Any?) -> Long?): Chain? {
    val id = ChainId.fromId(chainId) ?: return null
    return Chain(
        id = id,
        displayName = data["displayName"] as? String ?: id.displayName,
        lastSuccessAt = toMillis(data["lastSuccessAt"]),
        lastStatus = (data["lastStatus"] as? String)?.let { status ->
            IngestStatus.entries.firstOrNull { it.name == status }
        },
        itemCount = (data["itemCount"] as? Number)?.toInt() ?: 0,
    )
}

/**
 * משימה 40: דף comparisons/{id} ← השוואה. דף בלי רשימה או מצב מחזיר null.
 * את התוצאה (result) השרת כותב רק בסוף החישוב, ולכן עד אז היא null.
 */
fun comparisonFromData(id: String, data: Map<String, Any?>, toMillis: (Any?) -> Long?): Comparison? {
    val listId = data["listId"] as? String ?: return null
    val status = (data["status"] as? String)
        ?.let { s -> ComparisonStatus.entries.firstOrNull { it.name == s } } ?: return null
    return Comparison(
        id = id,
        listId = listId,
        requestedBy = data["requestedBy"] as? String ?: "",
        mode = if (data["mode"] == "BUDGET") ComparisonMode.BUDGET else ComparisonMode.LIST,
        budget = (data["budget"] as? Number)?.toInt(),
        status = status,
        step = (data["step"] as? Number)?.toInt() ?: 0, // השלב שמסך 12 מציג
        result = (data["result"] as? Map<*, *>)?.let { resultFromData(it, toMillis) },
        computeTimeMs = (data["computeTimeMs"] as? Number)?.toLong(),
        createdAt = toMillis(data["createdAt"]) ?: 0L,
    )
}

/** השדה result בדף ההשוואה ← תוצאת ההשוואה (מסך 13). */
private fun resultFromData(data: Map<*, *>, toMillis: (Any?) -> Long?): ComparisonResult = ComparisonResult(
    commonItems = (data["commonItems"] as? Number)?.toInt() ?: 0,
    missingItems = (data["missingItems"] as? List<*>).orEmpty().mapNotNull { missingItemFromData(it) },
    totals = chainMap(data["totals"]) { (it as? Number)?.toDouble() },
    cheapestChain = (data["cheapestChain"] as? String)?.let { ChainId.fromId(it) },
    budgetLeft = data["budgetLeft"]?.let { left -> chainMap(left) { (it as? Number)?.toDouble() } },
    breakdown = chainMap(data["breakdown"]) { raw ->
        val lines = (raw as? Map<*, *>)?.get("items") as? List<*>
        lines?.mapNotNull { line ->
            val row = line as? Map<*, *> ?: return@mapNotNull null
            PricedItem(
                row["barcode"] as? String ?: return@mapNotNull null,
                row["name"] as? String ?: return@mapNotNull null,
                (row["quantity"] as? Number)?.toInt() ?: return@mapNotNull null,
                (row["unitPrice"] as? Number)?.toDouble() ?: return@mapNotNull null,
                (row["cost"] as? Number)?.toDouble() ?: return@mapNotNull null,
            )
        }
    },
    pricesUpdatedAt = chainMap(data["pricesUpdatedAt"]) { toMillis(it) },
)

/** פריט חסר מתוך התוצאה: ברקוד, שם, כמות, והרשתות שבהן הוא כן נמכר. */
private fun missingItemFromData(value: Any?): MissingItem? {
    val fields = value as? Map<*, *> ?: return null
    return MissingItem(
        barcode = fields["barcode"] as? String ?: return null,
        name = fields["name"] as? String ?: "",
        quantity = (fields["quantity"] as? Number)?.toInt() ?: 1,
        foundIn = (fields["foundIn"] as? List<*>).orEmpty().mapNotNull { (it as? String)?.let(ChainId::fromId) },
    )
}

/** מפה של רשת ← ערך (למשל הסכום בכל רשת). רשת לא מוכרת או ערך ריק לא נכנסים. */
private fun <T> chainMap(value: Any?, convert: (Any?) -> T?): Map<ChainId, T> =
    (value as? Map<*, *>).orEmpty().mapNotNull { (key, v) ->
        val chain = (key as? String)?.let { ChainId.fromId(it) } ?: return@mapNotNull null
        convert(v)?.let { chain to it }
    }.toMap()
