package com.smartcart.app.data.source

import com.smartcart.app.data.model.Chain
import com.smartcart.app.data.model.ChainId
import com.smartcart.app.data.model.ChainPrice
import com.smartcart.app.data.model.IngestStatus
import com.smartcart.app.data.model.Product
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
