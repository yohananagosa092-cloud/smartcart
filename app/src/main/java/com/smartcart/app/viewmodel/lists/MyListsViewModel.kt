package com.smartcart.app.viewmodel.lists

import androidx.lifecycle.ViewModel
import com.smartcart.app.data.ServiceLocator
import com.smartcart.app.data.repository.ListRepository

class MyListsViewModel(private val lists: ListRepository = ServiceLocator.listRepository) : ViewModel() {
    suspend fun load() = lists.ownedLists().map { rows -> rows.sortedByDescending { it.updatedAt } }
}
