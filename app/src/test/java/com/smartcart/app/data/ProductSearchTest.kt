package com.smartcart.app.data

import com.smartcart.app.data.model.Product
import com.smartcart.app.data.repository.ProductRepository
import com.smartcart.app.data.source.DataSource
import com.smartcart.app.data.source.FakeDataSource
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class ProductSearchTest {
    private val source = object : DataSource by FakeDataSource(0) {
        override suspend fun searchProducts(prefix: String, limit: Int): List<Product> =
            (List(20) { "חטיף חלבון $it" } + listOf("שוקולד חלב", "חלב תנובה 3%"))
                .filter { name -> name.split(" ").any { it.startsWith(prefix) } }
                .take(limit)
                .mapIndexed { i, name -> Product(i.toString(), name, "", "", emptyMap()) }
    }
    private val repository = ProductRepository(source)

    @Test fun wholeWordsBeforePrefixes() = runTest {
        val results = repository.search("חלב").getOrThrow()
        assertEquals(20, results.size)
        assertEquals(listOf("חלב תנובה 3%", "שוקולד חלב"), results.take(2).map { it.name })
    }

    @Test fun brandAndMultipleWords() = runTest {
        for (term in listOf("תנובה", "חלב תנו", "תנובה חלב")) {
            assertEquals("חלב תנובה 3%", repository.search(term).getOrThrow().single().name)
        }
    }
}