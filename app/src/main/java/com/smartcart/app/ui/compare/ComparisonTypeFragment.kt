package com.smartcart.app.ui.compare

import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import com.smartcart.app.R
import com.smartcart.app.viewmodel.compare.ComparisonTypeViewModel

import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import com.smartcart.app.data.ErrorCode
import android.widget.EditText
import android.widget.RadioGroup
import androidx.core.widget.doAfterTextChanged
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.smartcart.app.data.model.ComparisonMode

class ComparisonTypeFragment : Fragment(R.layout.fragment_comparison_type) {
    private val model: ComparisonTypeViewModel by viewModels()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val nav = findNavController()
        view.findViewById<View>(R.id.flow_back).setOnClickListener { nav.popBackStack() }
        val listId = arguments?.getString("listId").orEmpty()
        if (listId.isBlank()) {
            nav.popBackStack()
            return
        }
        val modes = view.findViewById<RadioGroup>(R.id.modes)
        val amount = view.findViewById<EditText>(R.id.comparison_amount)
        val choices = view.findViewById<ChipGroup>(R.id.quick_amounts)
        val start = view.findViewById<TextView>(R.id.btn_to_comparing)
        val error = view.findViewById<TextView>(R.id.mode_error)
        model.load(listId, arguments?.getBoolean("budgetMode") == true)
        model.listSummary.observe(viewLifecycleOwner) {
            view.findViewById<TextView>(R.id.comparison_list).text = getString(R.string.owned_row, it.name, it.itemCount)
        }
        model.quickAmounts.forEach { value ->
            choices.addView(Chip(requireContext()).apply {
                text = "₪$value"
                setOnClickListener { model.chooseQuickAmount(value) }
            })
        }
        modes.setOnCheckedChangeListener { _, id ->
            val mode = if (id == R.id.mode_budget) ComparisonMode.BUDGET else ComparisonMode.LIST
            if (model.state.value?.mode != mode) model.chooseMode(mode)
        }
        amount.doAfterTextChanged {
            if (model.state.value?.budgetText != it.toString()) model.onBudgetTyped(it.toString())
        }
        start.setOnClickListener { model.start() }
        model.state.observe(viewLifecycleOwner) { state ->
            modes.check(if (state.budgetVisible) R.id.mode_budget else R.id.mode_list)
            view.findViewById<View>(R.id.budget_panel).isVisible = state.budgetVisible
            if (amount.text.toString() != state.budgetText) amount.setText(state.budgetText)
            amount.error = if (state.budgetError) getString(R.string.amount_invalid) else null
            amount.isEnabled = !state.loading
            for (group in listOf(modes, choices)) {
                for (i in 0 until group.childCount) group.getChildAt(i).isEnabled = !state.loading
            }
            start.isEnabled = state.canStart && !state.loading
            start.setText(if (state.loading) R.string.step_wait else R.string.btn_to_comparing)
            error.isVisible = state.error != null
            error.setText(if (state.error == ErrorCode.LIST_EMPTY) R.string.mode_empty else R.string.mode_failed)
            state.comparisonId?.let { id ->
                model.onNavigated()
                nav.navigate(R.id.action_comparisonType_to_comparing, bundleOf(
                    "listId" to listId, "comparisonId" to id,
                    "listName" to model.listSummary.value?.name,
                    "budget" to if (state.budgetVisible) state.budgetText.toIntOrNull() ?: 0 else 0
                ))
            }
        }
    }
}
