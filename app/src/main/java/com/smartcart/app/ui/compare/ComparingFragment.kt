package com.smartcart.app.ui.compare

import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import com.smartcart.app.R
import com.smartcart.app.viewmodel.compare.ComparingViewModel

import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import com.smartcart.app.data.ErrorCode
import android.widget.ProgressBar
import com.smartcart.app.viewmodel.compare.ComparingState

class ComparingFragment : Fragment(R.layout.fragment_comparing) {
    private val model: ComparingViewModel by viewModels()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val nav = findNavController()
        view.findViewById<View>(R.id.flow_back).setOnClickListener { nav.popBackStack() }
        val listId = arguments?.getString("listId").orEmpty()
        if (listId.isBlank()) {
            nav.popBackStack()
            return
        }
        val id = arguments?.getString("comparisonId").orEmpty()
        if (id.isBlank()) {
            nav.popBackStack()
            return
        }
        val retry = view.findViewById<View>(R.id.comparison_retry)
        retry.setOnClickListener { model.retry() }
        model.state.observe(viewLifecycleOwner) { state ->
            retry.isVisible = state.error != null
            view.findViewById<ProgressBar>(R.id.step_progress).progress = state.completedSteps
            view.findViewById<TextView>(R.id.step_label).text = when {
                state.error == ErrorCode.COMPARISON_TIMEOUT -> getString(R.string.step_timeout)
                state.error != null -> getString(R.string.step_failed)
                state.step == 0 -> getString(R.string.step_wait)
                state.step >= 5 -> getString(R.string.step_done)
                else -> getString(R.string.step_running, state.step)
            }
            view.findViewById<TextView>(R.id.step_details).text =
                ComparingState.STEPS.mapIndexed { index, label ->
                    val mark = when {
                        index < state.completedSteps -> "✓"
                        index + 1 == state.step -> "◉"
                        else -> "○"
                    }
                    "$mark  $label"
                }.joinToString("\n\n")
            state.doneComparisonId?.let { result ->
                model.onNavigated()
                nav.navigate(R.id.action_comparing_to_results, bundleOf("listId" to listId, "comparisonId" to result, "listName" to arguments?.getString("listName")))
            }
        }
        model.start(listId, id, arguments?.getInt("budget") ?: 0)
    }
}
