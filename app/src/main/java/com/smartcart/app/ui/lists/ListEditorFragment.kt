package com.smartcart.app.ui.lists

import android.os.Bundle
import android.view.View
import android.widget.Toast
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.os.bundleOf
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.smartcart.app.R
import com.smartcart.app.data.model.ListItem
import com.smartcart.app.ui.components.QuantitySelectorView
import com.smartcart.app.ui.components.SwipeRevealCard
import com.smartcart.app.viewmodel.lists.ListEditorViewModel
import kotlin.math.abs

/** מסך 10 · עריכת רשימה. מצייר את עצמו לפי ה-state של ה-ViewModel, ושולח לו כל פעולה. */
class ListEditorFragment : Fragment(R.layout.fragment_list_editor) {
    private val model: ListEditorViewModel by viewModels()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val id = arguments?.getString("listId").orEmpty()
        val title = view.findViewById<TextView>(R.id.list_title)
        val status = view.findViewById<TextView>(R.id.editor_status)
        val rows = view.findViewById<LinearLayout>(R.id.editor_items)
        val emptyDetail = view.findViewById<View>(R.id.editor_empty_detail)
        val share = view.findViewById<View>(R.id.editor_share)
        val menu = view.findViewById<View>(R.id.editor_menu)
        val actions = view.findViewById<View>(R.id.editor_actions)
        val members = view.findViewById<TextView>(R.id.editor_members)
        val add = view.findViewById<com.google.android.material.button.MaterialButton>(R.id.editor_add)
        val compare = view.findViewById<View>(R.id.editor_compare)
        val budget = view.findViewById<View>(R.id.editor_budget)
        val budgetLabel = view.findViewById<TextView>(R.id.editor_budget_label)
        val budgetLeft = view.findViewById<TextView>(R.id.editor_budget_left)
        val notePanel = view.findViewById<View>(R.id.editor_note_panel)
        val noteProduct = view.findViewById<TextView>(R.id.editor_note_product)
        val noteInput = view.findViewById<EditText>(R.id.editor_note_input)
        val noteSave = view.findViewById<View>(R.id.editor_note_save)
        val noteCancel = view.findViewById<View>(R.id.editor_note_cancel)
        var selectedItem: ListItem? = null
        // מה שכבר מצויר, כדי לבנות את השורות מחדש רק כשהפריטים או ההרשאה השתנו
        var shownItems: List<ListItem>? = null
        var shownEditable = false

        fun closeNote() {
            selectedItem = null
            val keyboard = ContextCompat.getSystemService(requireContext(), android.view.inputmethod.InputMethodManager::class.java)
            keyboard?.hideSoftInputFromWindow(noteInput.windowToken, 0)
            noteInput.clearFocus()
            notePanel.isVisible = false
        }
        noteCancel.setOnClickListener { closeNote() }
        noteSave.setOnClickListener {
            val item = selectedItem ?: return@setOnClickListener
            val value = noteInput.text.toString()
            model.changeNote(item, value)
            closeNote()
        }

        fun navigate(action: Int) = findNavController().navigate(action, bundleOf("listId" to id))
        fun showListAction(delete: Boolean) {
            actions.isVisible = false
            findNavController().navigate(R.id.action_listEditor_to_listAction, Bundle().apply {
                putString("listId", id)
                putBoolean("delete", delete)
            })
        }
        fun unavailable() {
            title.setText(R.string.list_editor_title)
            title.setOnClickListener(null)
            status.isVisible = true
            status.setText(R.string.list_missing)
            emptyDetail.isVisible = false
            if (notePanel.isVisible) closeNote()
            rows.removeAllViews()
            listOf(share, menu, actions, members, budget).forEach { it.isVisible = false }
            add.isEnabled = false
            compare.isEnabled = false
        }

        view.findViewById<View>(R.id.list_back).setOnClickListener { findNavController().popBackStack() }
        listOf(share, menu, members).forEach { it.isVisible = false }
        add.isEnabled = false
        compare.isEnabled = false
        if (id.isBlank()) {
            unavailable()
            return
        }

        add.setOnClickListener { navigate(R.id.action_listEditor_to_addProducts) }
        share.setOnClickListener { navigate(R.id.action_listEditor_to_shareList) }
        members.setOnClickListener { navigate(R.id.action_listEditor_to_members) }
        compare.setOnClickListener { navigate(R.id.action_listEditor_to_comparisonType) }
        fun openBudget() = findNavController().navigate(
            R.id.action_listEditor_to_comparisonType, bundleOf("listId" to id, "budgetMode" to true),
        )
        budget.setOnClickListener { openBudget() }
        menu.setOnClickListener {
            if (model.state.value?.isOwner == true) actions.isVisible = !actions.isVisible
        }
        view.findViewById<View>(R.id.editor_budget_action).setOnClickListener {
            actions.isVisible = false
            openBudget()
        }
        view.findViewById<View>(R.id.editor_rename_action).setOnClickListener { showListAction(delete = false) }
        view.findViewById<View>(R.id.editor_delete_action).setOnClickListener { showListAction(delete = true) }

        model.load(id)
        model.state.observe(viewLifecycleOwner) { state ->
            if (state.closed) { // הרשימה נמחקה, או שהמשתמשת הוסרה ממנה
                // משימה 59: מי שאיבדה גישה מקבלת הודעה. Toast נשאר על המסך גם אחרי החזרה אחורה
                if (state.accessLost) Toast.makeText(requireContext(), R.string.list_access_lost, Toast.LENGTH_LONG).show()
                findNavController().popBackStack(R.id.listEditorFragment, true)
                return@observe
            }
            state.error?.let {
                Snackbar.make(view, R.string.list_write_error, Snackbar.LENGTH_LONG).show()
                view.post { model.onErrorShown() }
            }
            if (state.name.isEmpty()) { // הרשימה עוד לא הגיעה, או שאי אפשר לקרוא אותה
                if (state.error != null) unavailable()
                return@observe
            }
            title.text = state.name
            val empty = state.items.isEmpty()
            status.isVisible = empty
            status.setTextAppearance(R.style.TextAppearance_SmartCart_TitleLarge)
            status.setText(R.string.editor_empty_title)
            emptyDetail.isVisible = empty
            status.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                topMargin = if (empty) resources.getDimensionPixelSize(R.dimen.editor_empty_spacing) else 0
            }
            add.setText(if (empty) R.string.editor_add_first else R.string.list_add)
            add.backgroundTintList = ContextCompat.getColorStateList(
                requireContext(), if (empty) R.color.sc_button_background else android.R.color.transparent,
            )
            add.setTextColor(ContextCompat.getColor(
                requireContext(), if (empty) R.color.sc_on_accent else R.color.sc_mint_primary,
            ))
            share.isVisible = state.isOwner
            menu.isVisible = state.isOwner
            if (!state.isOwner) actions.isVisible = false
            members.isVisible = true
            val initials = state.memberInitials.filter { it.isNotEmpty() }
            members.text = if (initials.isEmpty()) getString(R.string.list_members, state.memberCount)
                else getString(R.string.list_members_named, initials.joinToString(" · "))
            title.setOnClickListener(if (state.isOwner) View.OnClickListener { showListAction(delete = false) } else null)
            add.isVisible = state.canEdit
            add.isEnabled = state.canEdit
            compare.isEnabled = state.canCompare

            budget.isVisible = state.budget != null
            state.budget?.let { amount -> budgetLabel.text = getString(R.string.list_budget, amount) }
            budgetLeft.isVisible = state.budgetLeft != null
            state.budgetLeft?.let { left ->
                budgetLeft.text = getString(
                    if (left >= 0) R.string.list_budget_left else R.string.list_budget_over, abs(left),
                )
            }

            val editedItem = selectedItem
            if (editedItem != null && state.items.none { it.id == editedItem.id }) closeNote()
            if (state.items == shownItems && state.canEdit == shownEditable) return@observe
            shownItems = state.items
            shownEditable = state.canEdit
            rows.removeAllViews()
            state.items.forEach { item ->
                val row = layoutInflater.inflate(R.layout.list_item_row, rows, false) as SwipeRevealCard
                row.findViewById<TextView>(R.id.list_row_name).text = item.name
                val note = row.findViewById<TextView>(R.id.list_row_detail)
                note.text = item.note.ifBlank { getString(R.string.list_note) }
                val quantity = row.findViewById<QuantitySelectorView>(R.id.list_row_quantity)
                quantity.value = item.quantity
                quantity.isEnabled = state.canEdit
                if (state.canEdit) {
                    quantity.onValueChanged = { value -> model.changeQuantity(item, value) }
                    note.setOnClickListener {
                        if (selectedItem?.id == item.id) return@setOnClickListener
                        selectedItem = item
                        noteProduct.text = item.name
                        noteInput.setText(item.note)
                        notePanel.isVisible = true
                        notePanel.post { (view as ScrollView).smoothScrollTo(0, notePanel.top) }
                    }
                    val remove = row.findViewById<View>(R.id.list_row_remove)
                    remove.setOnClickListener {
                        confirm(R.string.list_remove_confirm, R.string.list_remove) { model.removeItem(item) }
                    }
                    row.onSwipe = { remove.isVisible = !remove.isVisible }
                    row.setOnLongClickListener {
                        remove.isVisible = true
                        true
                    }
                }
                rows.addView(row)
            }
        }
    }

    /** חלון אישור לפני פעולה שאי אפשר לבטל. */
    private fun confirm(message: Int, action: Int, accept: () -> Unit) {
        MaterialAlertDialogBuilder(requireContext()).setMessage(message)
            .setNegativeButton(R.string.sc_cancel, null)
            .setPositiveButton(action) { _, _ -> accept() }.show()
    }
}
