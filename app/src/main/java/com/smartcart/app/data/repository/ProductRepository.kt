package com.smartcart.app.data.repository

import com.smartcart.app.data.model.Chain
import com.smartcart.app.data.model.Product
import com.smartcart.app.data.safeCall
import com.smartcart.app.data.source.DataSource

/** קטלוג המוצרים והרשתות (מסכים 07, 12). */
class ProductRepository(private val dataSource: DataSource) {

    /**
     * חיפוש מוצרים במסך 07. שולחים לקטלוג את המילה הארוכה ביותר בחיפוש (היא הכי מדויקת,
     * והקטלוג מחזיר רק [SEARCH_LIMIT] תוצאות), ומשאירים רק מוצרים שכל מילה בחיפוש
     * היא תחילת מילה בשם שלהם.
     */
    suspend fun search(query: String): Result<List<Product>> = safeCall {
        val words = wordsOf(query)
        val longest = words.filter { it.length >= MIN_QUERY_LENGTH }.maxByOrNull { it.length }
        if (longest == null) {
            emptyList()
        } else {
            dataSource.searchProducts(longest, SEARCH_LIMIT).filter { product ->
                val nameWords = wordsOf(product.name)
                words.all { word -> nameWords.any { it.startsWith(word) } }
            }
        }
    }

    /** עמוד של מוצרים מהקטלוג לפי שם, לעיון בלי חיפוש (מסך 09). [after] = המוצר האחרון בעמוד הקודם. */
    suspend fun page(after: Product?) = safeCall { dataSource.catalog(after, SEARCH_LIMIT) }

    suspend fun chains(): Result<List<Chain>> = safeCall { dataSource.getChains() }

    companion object {
        /** התחיליות בקטלוג מתחילות באורך 2, ולכן החיפוש מתחיל מ-2 תווים. */
        const val MIN_QUERY_LENGTH = 2
        const val SEARCH_LIMIT = 20

        /** כל תו שאינו אות או ספרה מפריד בין מילים (רווח, מקף, %), כמו ב-searchPrefixes של ingestPrices. */
        private val WORD_SEPARATORS = Regex("[^\\p{L}\\p{N}]+")

        /**
         * המילים בטקסט, באותיות קטנות, מפורקות בדיוק כמו בשרת.
         * לדוגמה "קוקה-קולה 1.5 ל׳" ← קוקה, קולה, 1, 5, ל.
         */
        fun wordsOf(text: String): List<String> =
            text.lowercase().split(WORD_SEPARATORS).filter { it.isNotEmpty() }
    }
}
