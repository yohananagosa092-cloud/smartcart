package com.smartcart.app.data.repository

import com.smartcart.app.data.AppException
import com.smartcart.app.data.ErrorCode
import com.smartcart.app.data.model.ChainId
import com.smartcart.app.data.model.Comparison
import com.smartcart.app.data.model.ComparisonMode
import com.smartcart.app.data.model.PricedItem
import com.smartcart.app.data.safeCall
import com.smartcart.app.data.source.DataSource
import com.smartcart.app.data.source.requireUid
import kotlinx.coroutines.flow.Flow

/** השוואת הסל בין הרשתות (מסכים 11–14). */
class ComparisonRepository(private val dataSource: DataSource) {

    /**
     * משימה 40, שלב א (מסך 11): בודקת את הבקשה ויוצרת מסמך השוואה במצב "ממתינה".
     * עוד לא מחשבת. מחזירה את המזהה, כדי שמסך 12 יאזין לו ויקרא לשרת.
     *
     * @param budget התקציב בשקלים (1–10,000). חובה רק בהשוואה לפי תקציב.
     */
    suspend fun createComparison(listId: String, mode: ComparisonMode, budget: Int? = null): Result<String> =
        safeCall {
            val validBudget = when (mode) {
                ComparisonMode.LIST -> null
                ComparisonMode.BUDGET ->
                    budget?.takeIf { it in 1..10_000 } ?: throw AppException(ErrorCode.INVALID_BUDGET)
            }
            // רשימה ריקה: עוצרים כבר במסך 11, בלי ליצור מסמך ובלי לעבור למסך 12
            if (dataSource.getItems(listId).none { it.barcode.isNotBlank() }) throw AppException(ErrorCode.LIST_EMPTY)
            dataSource.createComparison(listId, dataSource.requireUid(), mode, validBudget)
        }

    /** משימה 40, שלב ב (מסך 12): קוראת לפונקציה compareBasket בשרת, ומחכה עד שהחישוב מסתיים. */
    suspend fun runComparison(listId: String, comparisonId: String): Result<Unit> = safeCall {
        dataSource.compareBasket(listId, comparisonId)
        Unit
    }

    /** משימה 40 (מסך 12): ההשוואה, ושוב בכל פעם שהשרת מקדם שלב או מסיים. */
    fun observeComparison(comparisonId: String): Flow<Comparison?> =
        dataSource.observeComparison(comparisonId)

    /**
     * שני השלבים יחד: יוצרת השוואה ומחכה לתוצאה. משמשת בבדיקות,
     * שבהן אין מסך 12 ורוצים לבדוק את החישוב מההתחלה עד הסוף.
     */
    suspend fun startComparison(listId: String, mode: ComparisonMode, budget: Int? = null): Result<String> =
        safeCall {
            val comparisonId = createComparison(listId, mode, budget).getOrThrow()
            runComparison(listId, comparisonId).getOrThrow()
            comparisonId
        }

    suspend fun comparison(comparisonId: String): Result<Comparison?> = safeCall {
        dataSource.getComparison(comparisonId)
    }

    /** מסך 14: כל פריטי הסל המשותף והמחיר של כל אחד מהם ברשת אחת. */
    suspend fun chainBreakdown(listId: String, chain: ChainId): Result<List<PricedItem>> = safeCall {
        val items = dataSource.getItems(listId).filter { it.barcode.isNotBlank() }
        val products = dataSource.getProducts(items.map { it.barcode }).associateBy { it.barcode }
        items.mapNotNull { item ->
            val prices = products[item.barcode]?.prices
            // פריט שחסר ברשת אחת לפחות אינו בסל המשותף
            if (prices == null || !prices.keys.containsAll(ChainId.entries)) return@mapNotNull null
            val unitPrice = prices.getValue(chain).price
            PricedItem(
                barcode = item.barcode,
                name = item.name,
                quantity = item.quantity,
                unitPrice = unitPrice,
                cost = Math.round(unitPrice * 100) * item.quantity / 100.0,
            )
        }
    }
}
