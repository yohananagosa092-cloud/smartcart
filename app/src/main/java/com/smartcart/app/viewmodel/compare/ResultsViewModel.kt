package com.smartcart.app.viewmodel.compare

import androidx.lifecycle.ViewModel
import com.smartcart.app.data.ServiceLocator

class ResultsViewModel : ViewModel() {
    suspend fun result(listId: String, comparisonId: String) =
        ServiceLocator.comparisonRepository.comparison(comparisonId).getOrNull()
            ?.takeIf { it.listId == listId }?.result
}
