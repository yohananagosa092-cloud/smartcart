package com.smartcart.app.viewmodel.lists

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.smartcart.app.data.ServiceLocator
import com.smartcart.app.data.model.Product
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class AddProductsViewModel : ViewModel() {
    data class Results(val products: List<Product> = emptyList(), val loading: Boolean = false,
        val empty: Boolean = false, val failed: Boolean = false)
    private val products = ServiceLocator.productRepository
    private val items = ServiceLocator.itemRepository
    private var lookup: Job? = null
    private val _results = MutableStateFlow(Results())
    val results = _results.asStateFlow()
    private val _saving = MutableStateFlow(false)
    val saving = _saving.asStateFlow()

    private val cache get() = ServiceLocator.cacheRepository
    private var cursor: Product? = null
    var more = false
        private set

    suspend fun history() = cache.searchHistory().first()

    fun browse(reset: Boolean) {
        lookup?.cancel()
        if (reset) cursor = null
        val previous = if (reset) emptyList() else results.value.products
        lookup = viewModelScope.launch {
            more = false
            _results.value = Results(products = previous, loading = true)
            val recent = if (reset) cache.recentProducts().first().map {
                Product(it.barcode, it.name, "", it.unitDescription, emptyMap())
            } else emptyList()
            products.page(cursor).onSuccess { page ->
                cursor = page.lastOrNull() ?: cursor
                more = page.size == 20
                val all = (previous + recent + page).distinctBy { it.barcode }
                _results.value = Results(products = all, empty = all.isEmpty())
            }.onFailure {
                more = true
                _results.value = Results(products = previous + recent, failed = true)
            }
        }
    }

    fun search(query: String) {
        lookup?.cancel()
        _results.value = Results()
        if (query.trim().length < 2) return
        lookup = viewModelScope.launch {
            delay(250)
            _results.value = Results(loading = true)
            val found = products.search(query)
            show(found)
            if (found.isSuccess) cache.rememberSearch(query)
        }
    }

    private fun show(result: Result<List<Product>>) {
        _results.value = result.fold(
            onSuccess = { Results(products = it, empty = it.isEmpty()) },
            onFailure = { Results(failed = true) },
        )
    }

    suspend fun add(listId: String, product: Product): Boolean =
        save {
            val saved = items.addProduct(listId, product).isSuccess
            if (saved) cache.rememberProduct(product)
            saved
        }

    suspend fun addFree(listId: String, name: String, quantity: Int, note: String): Boolean =
        save { items.addFreeItem(listId, name, quantity, note).isSuccess }

    private suspend fun save(write: suspend () -> Boolean): Boolean {
        if (_saving.value) return false
        _saving.value = true
        return try { write() } finally { _saving.value = false }
    }
}
