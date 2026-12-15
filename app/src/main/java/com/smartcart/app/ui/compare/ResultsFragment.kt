package com.smartcart.app.ui.compare

import android.os.Bundle
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import com.smartcart.app.R
import com.smartcart.app.data.ServiceLocator
import com.smartcart.app.data.model.ChainId
import com.smartcart.app.data.model.ComparisonResult
import com.smartcart.app.ui.components.FlowScreen
import com.smartcart.app.viewmodel.compare.ResultsViewModel
import kotlinx.coroutines.launch
import kotlin.math.abs

internal fun money(value: Double) = "₪%.2f".format(value)

class ResultsFragment : FlowScreen("תוצאות ההשוואה") {
    private val model: ResultsViewModel by viewModels()

    override fun render() {
        content.removeAllViews()
        label("טוענת את תוצאות ההשוואה…")
        viewLifecycleOwner.lifecycleScope.launch {
            val result = model.result(listId, arguments?.getString("comparisonId").orEmpty())
            content.removeAllViews()
            if (result == null) {
                label(getString(R.string.summary_error))
                action("נסי שוב") { render() }
                return@launch
            }
            show(result)
        }
    }

    private fun show(result: ComparisonResult) {
        arguments?.getString("listName")?.let { label(it, true) }
        label(getString(R.string.summary_counts, result.commonItems, result.missingItems.size))
        val sorted = result.totals.entries.sortedBy { it.value }
        if (result.commonItems == 0 || sorted.isEmpty()) {
            label("אין סל משותף להשוואה", true)
        } else {
            val (first, minimum) = sorted.first()
            val winners = sorted.filter { it.value == minimum }.joinToString(" · ") { it.key.displayName }
            label("הכי זול · $winners\n" + money(minimum), true)
            label("חיסכון לעומת הרשת היקרה ביותר · " + money(sorted.last().value - minimum))
            val balance = result.budgetLeft?.get(first)
            if (balance != null) label(budget(balance), true)
            sorted.forEachIndexed { index, (chain, price) ->
                val detail = result.budgetLeft?.get(chain)?.let { "\n" + budget(it) }.orEmpty()
                action("${index + 1}   ${chain.displayName} · ${money(price)}$detail") {
                    nav.navigate(R.id.action_results_to_chainBreakdown, Bundle(requireArguments()).apply {
                        putString("chain", chain.id)
                    })
                }
            }
            if (balance != null && balance < 0) {
                label("כל הרשתות חורגות מהתקציב", true)
                result.breakdown[first].orEmpty().sortedByDescending { it.cost }.take(3).forEach { line ->
                    action("הסרת ${line.name} · ${money(line.cost)}") {
                        AlertDialog.Builder(requireContext()).setMessage("להסיר את ${line.name} מהרשימה?")
                            .setNegativeButton("ביטול", null).setPositiveButton("הסרה") { _, _ ->
                                viewLifecycleOwner.lifecycleScope.launch {
                                    val items = ServiceLocator.itemRepository
                                    val row = items.items(listId).getOrNull()?.singleOrNull { it.barcode == line.barcode }
                                    if (row != null && row.quantity == line.quantity && items.removeItem(listId, row.id).isSuccess)
                                        nav.popBackStack(R.id.comparisonTypeFragment, false)
                                    else label("לא ניתן להסיר את הפריט. בדקי את הרשימה וההרשאות.")
                                }
                            }.show()
                    }
                }
                action("עדכון התקציב") { nav.popBackStack(R.id.comparisonTypeFragment, false) }
            }
        }
        val unavailable = ChainId.entries.filterNot { it in result.totals }
        if (unavailable.isNotEmpty()) label("אין מחיר זמין · " + unavailable.joinToString { it.displayName })
        if (result.missingItems.isNotEmpty()) label("פריטים שלא נכללו בסכום", true)
        result.missingItems.forEach { item ->
            val found = item.foundIn.joinToString { it.displayName }
            label("${item.name} × ${item.quantity}\n" + if (found.isBlank()) "לא נמצא ברשתות" else "נמצא אצל $found")
        }
    }

    private fun budget(left: Double) = if (left >= 0) "בתוך התקציב · נותרו " + money(left)
        else "חריגה מהתקציב · " + money(abs(left))
}
