package com.smartcart.app.ui.lists

import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ListView
import com.smartcart.app.data.model.Product
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.tabs.TabLayout
import com.smartcart.app.R
import com.smartcart.app.viewmodel.lists.AddProductsViewModel
import kotlinx.coroutines.launch

class AddProductsFragment : Fragment(R.layout.fragment_add_products) {
    private val model: AddProductsViewModel by viewModels()
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val listId = arguments?.getString("listId").orEmpty()
        if (listId.isBlank()) {
            findNavController().popBackStack()
            return
        }
        val results = view as ListView
        val header = layoutInflater.inflate(R.layout.product_results_header, results, false)
        val footer = layoutInflater.inflate(R.layout.product_results_footer, results, false)
        results.addHeaderView(header, null, false)
        results.addFooterView(footer, null, false)
        results.setItemsCanFocus(true)
        val tabs = header.findViewById<TabLayout>(R.id.product_tabs)
        val query = header.findViewById<EditText>(R.id.product_query)
        val freeName = header.findViewById<EditText>(R.id.product_free_name)
        val freeQuantity = header.findViewById<EditText>(R.id.product_free_quantity)
        val freeNote = header.findViewById<EditText>(R.id.product_free_note)
        val status = header.findViewById<TextView>(R.id.product_status)
        val addFree = header.findViewById<View>(R.id.product_free_add)
        val fallback = footer.findViewById<TextView>(R.id.product_fallback)
        val freeShortcut = footer.findViewById<View>(R.id.product_free_shortcut)
        val done = footer.findViewById<View>(R.id.product_done)
        val back = header.findViewById<View>(R.id.list_back)

        val more = footer.findViewById<TextView>(R.id.load_catalog)
        val history = header.findViewById<LinearLayout>(R.id.search_history)
        val free = header.findViewById<View>(R.id.product_free)
        val adapter = ProductRows { product ->
            viewLifecycleOwner.lifecycleScope.launch {
                if (model.saving.value) return@launch
                val success = model.add(listId, product)
                Snackbar.make(view, if (success) R.string.list_write_ok else R.string.list_write_error,
                    Snackbar.LENGTH_SHORT).show()
            }
        }
        results.adapter = adapter
        more.setOnClickListener { model.browse(false) }
        viewLifecycleOwner.lifecycleScope.launch {
            model.history().forEach { term ->
                history.addView(android.widget.Button(requireContext()).apply {
                    text = term
                    setOnClickListener { query.setText(term) }
                })
            }
        }
        query.doAfterTextChanged { if (tabs.selectedTabPosition == 0) model.search(it.toString()) }
        freeName.doAfterTextChanged { freeName.error = null }
        freeQuantity.doAfterTextChanged { freeQuantity.error = null }
        val openFree = View.OnClickListener {
            freeName.setText(query.text)
            free.isVisible = true
            header.findViewById<View>(R.id.product_search).isVisible = false
            history.isVisible = false
            tabs.isVisible = false
            model.search("")
            freeName.requestFocus()
        }
        fallback.setOnClickListener(openFree)
        freeShortcut.setOnClickListener(openFree)
        back.setOnClickListener {
            if (!free.isVisible) findNavController().popBackStack() else {
                free.isVisible = false
                tabs.isVisible = true
                header.findViewById<View>(R.id.product_search).isVisible = true
                model.search(query.text.toString())
            }
        }
        done.setOnClickListener { findNavController().popBackStack() }
        addFree.setOnClickListener {
            if (freeName.text.isNullOrBlank()) {
                freeName.error = getString(R.string.list_free_name)
                return@setOnClickListener
            }
            val quantity = freeQuantity.text.toString().toIntOrNull()
            if (quantity == null || quantity !in 1..999) {
                freeQuantity.error = getString(R.string.list_quantity_invalid)
                return@setOnClickListener
            }
            viewLifecycleOwner.lifecycleScope.launch {
                if (model.addFree(listId, freeName.text.toString(), quantity, freeNote.text.toString())) {
                    freeName.text?.clear()
                    freeQuantity.setText(R.string.list_default_quantity)
                    freeNote.text?.clear()
                    Snackbar.make(view, R.string.list_write_ok, Snackbar.LENGTH_SHORT).show()
                } else {
                    Snackbar.make(view, R.string.list_write_error, Snackbar.LENGTH_LONG).show()
                }
            }
        }
        tabs.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) {
                header.findViewById<View>(R.id.product_search).isVisible = tab.position == 0
                free.isVisible = false
                fallback.isVisible = false
                freeShortcut.isVisible = false
                header.findViewById<TextView>(R.id.list_title).setText(
                    if (tab.position == 0) R.string.list_add_title else R.string.list_products_title,
                )
                if (tab.position == 0) model.search(query.text.toString()) else model.browse(true)
            }

            override fun onTabUnselected(tab: TabLayout.Tab) = Unit

            override fun onTabReselected(tab: TabLayout.Tab) = Unit
        })
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    model.results.collect { state ->
                        val browsing = tabs.selectedTabPosition == 1
                        more.isVisible = browsing && model.more && !state.loading
                        more.text = if (state.failed) "נסי שוב" else "מוצרים נוספים"
                        history.isVisible = !browsing && !free.isVisible && query.text.isNullOrBlank()
                        val message = when {
                            state.loading -> R.string.list_loading
                            state.failed -> R.string.list_lookup_error
                            state.empty -> R.string.list_not_found
                            state.products.isNotEmpty() -> R.string.list_results
                            else -> null
                        }
                        status.isVisible = message != null
                        message?.let(status::setText)
                        val emptySearch = tabs.selectedTabPosition == 0 && state.empty
                        status.setTextAppearance(if (emptySearch) R.style.TextAppearance_SmartCart_TitleLarge
                            else R.style.TextAppearance_SmartCart_Body)
                        header.findViewById<View>(R.id.product_empty_detail).isVisible = emptySearch
                        fallback.isVisible = emptySearch
                        freeShortcut.isVisible = tabs.selectedTabPosition == 0 && state.products.isNotEmpty()
                        if (emptySearch) fallback.text = getString(R.string.list_free_from_query, query.text.toString().trim())
                        adapter.submit(state.products)
                    }
                }
                launch {
                    model.saving.collect { saving -> addFree.isEnabled = !saving }
                }
            }
        }
    }

    private class ProductRows(private val onAdd: (Product) -> Unit) : BaseAdapter() {
        private var products = emptyList<Product>()

        fun submit(next: List<Product>) {
            if (products == next) return
            products = next
            notifyDataSetChanged()
        }

        override fun getCount() = products.size
        override fun getItem(position: Int) = products[position]
        override fun getItemId(position: Int) = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val row = convertView ?: LinearLayout(parent.context).apply {
                val inset = (24 * resources.displayMetrics.density).toInt()
                setPadding(inset, 0, inset, 0)
                View.inflate(context, R.layout.list_product_row, this)
            }
            val product = getItem(position)
            row.findViewById<TextView>(R.id.list_row_name).text = product.name
            row.findViewById<TextView>(R.id.list_row_detail).text =
                listOf(product.unitDescription, product.barcode).filter(String::isNotBlank).joinToString(" · ")
            val add = row.findViewById<View>(R.id.list_row_add)
            add.contentDescription = row.context.getString(R.string.list_add_product, product.name)
            add.setOnClickListener { onAdd(product) }
            return row
        }
    }
}
