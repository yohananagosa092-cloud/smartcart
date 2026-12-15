package com.smartcart.app.viewmodel.compare

import androidx.lifecycle.ViewModel
import com.smartcart.app.data.ServiceLocator
import com.smartcart.app.data.model.ComparisonResult
import com.smartcart.app.data.model.ComparisonStatus
import com.smartcart.app.data.repository.ComparisonRepository

class ResultsViewModel(private val comparisons: ComparisonRepository = ServiceLocator.comparisonRepository) : ViewModel() {
    suspend fun result(listId: String, comparisonId: String): ComparisonResult? {
        if (listId.isBlank() || comparisonId.isBlank()) return null
        return comparisons.comparison(comparisonId).getOrNull()
            ?.takeIf { it.listId == listId && it.status == ComparisonStatus.DONE }
            ?.result?.takeIf { it.commonItems == 0 || it.totals.isNotEmpty() }
    }
}
