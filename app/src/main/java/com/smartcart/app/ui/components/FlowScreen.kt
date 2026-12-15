package com.smartcart.app.ui.components

import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import com.google.android.material.button.MaterialButton
import com.smartcart.app.R

abstract class FlowScreen(private val heading: String) : Fragment(R.layout.fragment_flow) {
    protected val content get() = requireView().findViewById<LinearLayout>(R.id.flow_content)
    protected val nav get() = findNavController()
    protected val listId get() = arguments?.getString("listId").orEmpty()
    protected fun label(value: String, emphasis: Boolean = false) = TextView(requireContext()).apply {
        setTextAppearance(if (emphasis) R.style.TextAppearance_SmartCart_TitleLarge else R.style.TextAppearance_SmartCart_Body)
        text = value
        setPaddingRelative(0, (16 * resources.displayMetrics.density).toInt(), 0, 0)
        content.addView(this)
    }
    protected fun action(value: String, click: () -> Unit) = MaterialButton(requireContext(), null,
        com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
        text = value
        isAllCaps = false
        setOnClickListener { click() }
        content.addView(this, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = (12 * resources.displayMetrics.density).toInt()
        })
    }
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        view.findViewById<TextView>(R.id.flow_heading).text = heading
        view.findViewById<View>(R.id.flow_back).setOnClickListener { nav.popBackStack() }
        render()
    }
    protected abstract fun render()
}
