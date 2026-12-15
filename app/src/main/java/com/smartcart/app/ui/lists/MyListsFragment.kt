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
        fun refresh() {
            retry.isVisible = false
            status.setText(R.string.lists_status)
            rows.removeAllViews()
            viewLifecycleOwner.lifecycleScope.launch {
                model.load().onSuccess { lists ->
                    status.isVisible = lists.isEmpty()
                    status.setText(R.string.lists_empty)
                    lists.forEach { list ->
                        rows.addView(MaterialButton(requireContext(), null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                            text = getString(R.string.owned_row, list.name, list.itemCount)
                            setOnClickListener {
                                nav.navigate(R.id.action_myLists_to_listEditor, bundleOf("listId" to list.id))
                            }
                        })
                    }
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
