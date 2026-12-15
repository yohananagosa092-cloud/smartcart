package com.smartcart.app.viewmodel.lists

import androidx.lifecycle.ViewModel
import com.smartcart.app.data.model.ShoppingList
import com.smartcart.app.data.ServiceLocator
import com.smartcart.app.data.repository.ListRepository

class MyListsViewModel(private val lists: ListRepository = ServiceLocator.listRepository) : ViewModel() {
    fun filter(rows: List<ShoppingList>, query: String, option: Int) = rows.filter {
        it.name.contains(query.trim(), ignoreCase = true) && when (option) {
            1 -> it.memberUids.size == 1
            2 -> it.memberUids.size > 1
            3 -> it.lastComparisonId != null
            else -> true
        }
    }

    suspend fun load() = lists.ownedLists().map { rows -> rows.sortedByDescending { it.updatedAt } }
}
