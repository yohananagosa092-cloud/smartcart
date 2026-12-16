package com.smartcart.app.ui.lists

import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import com.smartcart.app.R
import com.smartcart.app.viewmodel.lists.MyListsViewModel

import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import android.widget.LinearLayout
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.Spinner
import androidx.core.widget.doAfterTextChanged
import com.smartcart.app.data.model.ShoppingList
import com.google.android.material.button.MaterialButton

class MyListsFragment : Fragment(R.layout.fragment_my_lists) {
    private val model: MyListsViewModel by viewModels()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val nav = findNavController()
        view.findViewById<View>(R.id.flow_back).setOnClickListener { nav.popBackStack() }
        val rows = view.findViewById<LinearLayout>(R.id.owned_rows)
        val status = view.findViewById<TextView>(R.id.lists_status)
        val retry = view.findViewById<View>(R.id.lists_retry)
        view.findViewById<View>(R.id.lists_create).setOnClickListener { nav.navigate(R.id.newListFragment) }
        val search = view.findViewById<EditText>(R.id.list_query)
        val filter = view.findViewById<Spinner>(R.id.list_filter)
        filter.adapter = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_dropdown_item,
            listOf("הכול", "פרטיות", "משותפות", "הושוו"))
        var loaded: List<ShoppingList>? = null
        fun render() {
            val all = loaded ?: return
            val lists = model.filter(all, search.text.toString(), filter.selectedItemPosition)
            rows.removeAllViews()
            status.isVisible = lists.isEmpty()
            status.text = if (all.isEmpty()) getString(R.string.lists_empty) else "לא נמצאו רשימות מתאימות"
            lists.forEach { list ->
                rows.addView(MaterialButton(requireContext(), null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                    text = buildString {
                        append(getString(R.string.owned_row, list.name, list.itemCount))
                        if (list.memberUids.size > 1) append(" · משותפת")
                        append("\n")
                        val price = list.lastCheapestTotal
                        if (price != null && list.lastCheapestChain != null)
                            append(getString(R.string.summary_price, list.lastCheapestChain.displayName, price))
                        else append(if (list.lastComparisonId == null) "טרם הושוותה" else "אין סל משותף")
                    }
                    setOnClickListener { nav.navigate(R.id.action_myLists_to_listEditor, bundleOf("listId" to list.id)) }
                })
            }
        }
        search.doAfterTextChanged { render() }
        filter.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, child: View?, index: Int, id: Long) = render()
            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
        fun refresh() {
            retry.isVisible = false
            status.setText(R.string.lists_status)
            rows.removeAllViews()
            viewLifecycleOwner.lifecycleScope.launch {
                model.load().onSuccess { lists ->
                    loaded = lists
                    render()
                }.onFailure {
                    status.setText(it.listErrorMessage(R.string.sc_lists_loading_error))
                    retry.isVisible = true
                }
            }
        }
        retry.setOnClickListener { refresh() }
        refresh()
    }
}
