package com.smartcart.app.ui.sharing

import android.os.Bundle
import androidx.lifecycle.lifecycleScope
import com.smartcart.app.R
import com.smartcart.app.data.ServiceLocator
import com.smartcart.app.ui.components.FlowScreen
import kotlinx.coroutines.launch

class SharedListsFragment : FlowScreen("שיתפו איתי") {
    override fun render() {
        content.removeAllViews()
        action("הצטרפות באמצעות קישור") { nav.navigate(R.id.action_sharedLists_to_joinList) }
        val lists = ServiceLocator.listRepository
        viewLifecycleOwner.lifecycleScope.launch {
            lists.myLists().onSuccess { all ->
                val shared = all.filterNot(lists::isOwner)
                if (shared.isEmpty()) label("עדיין לא שיתפו איתך רשימות")
                shared.forEach { list ->
                    action(getString(R.string.owned_row, list.name, list.itemCount)) {
                        nav.navigate(R.id.action_sharedLists_to_listEditor, Bundle().apply { putString("listId", list.id) })
                    }
                }
            }.onFailure {
                label("לא ניתן לטעון את הרשימות")
                action("נסי שוב") { render() }
            }
        }
    }
}
