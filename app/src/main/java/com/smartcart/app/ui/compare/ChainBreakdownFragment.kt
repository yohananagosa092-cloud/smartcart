package com.smartcart.app.ui.compare

import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import com.smartcart.app.data.model.ChainId
import com.smartcart.app.ui.components.FlowScreen
import com.smartcart.app.viewmodel.compare.ResultsViewModel
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

class ChainBreakdownFragment : FlowScreen("פירוט לפי רשת") {
    private val model: ResultsViewModel by viewModels()
    override fun render() {
        content.removeAllViews()
        val chain = ChainId.fromId(arguments?.getString("chain").orEmpty()) ?: return
        label(chain.displayName, true)
        viewLifecycleOwner.lifecycleScope.launch {
            val result = model.result(listId, arguments?.getString("comparisonId").orEmpty())
            val rows = result?.breakdown?.get(chain)
            if (rows.isNullOrEmpty()) {
                label("פירוט ההשוואה אינו זמין")
                action("נסי שוב") { render() }
                return@launch
            }
            rows.forEach { label("${it.name}\n${it.quantity} × ${money(it.unitPrice)} · ${money(it.cost)}") }
            result.totals[chain]?.let { label("סה״כ " + money(it), true) }
            result.pricesUpdatedAt[chain]?.let {
                label("עדכון אחרון · " + DateFormat.getDateTimeInstance().format(Date(it)))
                if (System.currentTimeMillis() - it > 48 * 3600_000L) label("המחירים לא עודכנו יותר מ־48 שעות")
            }
        }
    }
}
