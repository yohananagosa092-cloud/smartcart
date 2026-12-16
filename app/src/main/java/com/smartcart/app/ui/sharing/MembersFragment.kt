package com.smartcart.app.ui.sharing

import android.os.Bundle
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import com.smartcart.app.R
import com.smartcart.app.data.ServiceLocator
import com.smartcart.app.data.model.Role
import com.smartcart.app.ui.components.FlowScreen
import kotlinx.coroutines.launch

class MembersFragment : FlowScreen("משתתפות ברשימה") {
    override fun render() {
        content.removeAllViews()
        val repo = ServiceLocator.sharingRepository
        val lists = ServiceLocator.listRepository
        viewLifecycleOwner.lifecycleScope.launch {
            val owner = lists.getList(listId).getOrNull()?.let(lists::isOwner) == true
            if (owner) action("שיתוף הרשימה") { nav.navigate(R.id.action_members_to_shareList, Bundle(requireArguments())) }
            repo.members(listId).onSuccess { members ->
                members.forEach { person ->
                    val role = when (person.role) {
                        Role.OWNER -> "בעלת הרשימה"
                        Role.EDITOR -> "עריכה"
                        Role.VIEWER -> "צפייה בלבד"
                    }
                    label("${person.displayName} · $role", true)
                    if (owner && person.role != Role.OWNER) action("הסרה מהרשימה") {
                        AlertDialog.Builder(requireContext()).setMessage("להסיר את ${person.displayName}?")
                            .setNegativeButton("ביטול", null).setPositiveButton("הסרה") { _, _ ->
                                viewLifecycleOwner.lifecycleScope.launch {
                                    if (repo.removeMember(listId, person.uid).getOrDefault(false)) render()
                                    else label("ההסרה נכשלה")
                                }
                            }.show()
                    }
                }
            }.onFailure { label("טעינת המשתתפות נכשלה") }
        }
    }
}
