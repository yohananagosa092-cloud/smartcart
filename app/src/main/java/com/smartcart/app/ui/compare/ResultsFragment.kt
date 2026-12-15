package com.smartcart.app.ui.compare

import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import kotlinx.coroutines.launch
import com.smartcart.app.R
import com.smartcart.app.viewmodel.compare.ResultsViewModel

class ResultsFragment : Fragment(R.layout.fragment_results) {
    private val model: ResultsViewModel by viewModels()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        view.findViewById<TextView>(R.id.screen_title).setText(R.string.comparison_summary)
        view.findViewById<View>(R.id.btn_to_chain_breakdown).setOnClickListener {
            findNavController().navigate(R.id.action_results_to_chainBreakdown, arguments)
        }
        val summary = view.findViewById<TextView>(R.id.result_totals)
        val listId = arguments?.getString("listId").orEmpty()
        val id = arguments?.getString("comparisonId").orEmpty()
        viewLifecycleOwner.lifecycleScope.launch {
            val result = model.result(listId, id)
            if (result == null) {
                summary.setText(R.string.summary_error)
                return@launch
            }
            view.findViewById<View>(R.id.btn_to_chain_breakdown).visibility = View.VISIBLE
            summary.text = buildString {
                append(getString(R.string.summary_counts, result.commonItems, result.missingItems.size))
                for ((chain, price) in result.totals.entries.sortedBy { it.value }) {
                    append("\n\n").append(getString(R.string.summary_price, chain.displayName, price))
                    result.budgetLeft?.get(chain)?.let {
                        append("\n").append(getString(R.string.summary_balance, it))
                    }
                }
            }
        }
    }
}
