package com.smartcart.app.ui.sharing

import android.net.Uri
import android.os.Bundle
import android.widget.EditText
import androidx.lifecycle.lifecycleScope
import com.google.firebase.FirebaseApp
import com.smartcart.app.R
import com.smartcart.app.data.ServiceLocator
import com.smartcart.app.data.model.Role
import com.smartcart.app.ui.components.FlowScreen
import kotlinx.coroutines.launch

internal fun invitationToken(uri: Uri?): String? {
    val project = FirebaseApp.getInstance().options.projectId
    if (uri?.scheme != "https" || uri.host != "$project.web.app" ||
        uri.pathSegments.size != 2 || uri.pathSegments[0] != "join") return null
    return uri.lastPathSegment?.takeIf { it.matches(Regex("[a-zA-Z0-9_-]{8,128}")) }
}

class JoinListFragment : FlowScreen("הצטרפות לרשימה") {
    private val repo get() = ServiceLocator.sharingRepository
    override fun render() {
        content.removeAllViews()
        val token = arguments?.getString("token")
        if (token != null) return preview(token)
        val input = EditText(requireContext()).apply { hint = "הדביקי קישור להזמנה" }
        content.addView(input)
        action("הצגת פרטי הרשימה") {
            val parsed = invitationToken(Uri.parse(input.text.toString().trim()))
            if (parsed == null) input.error = "הקישור אינו תקין" else preview(parsed)
        }
    }

    private fun preview(token: String) {
        content.removeAllViews()
        val status = label("בודקת את הקישור…")
        viewLifecycleOwner.lifecycleScope.launch {
            val link = repo.inviteLink(token).getOrNull()
            if (link == null || !link.active) {
                status.text = "הקישור אינו זמין או בוטל"
                action("נסי שוב") { render() }
                return@launch
            }
            status.text = "${link.ownerName} שיתפה איתך רשימה"
            label(getString(R.string.owned_row, link.listName, link.itemCount), true)
            label(link.memberNames.joinToString(" · "))
            label(if (link.role == Role.VIEWER) "צפייה בלבד" else "ניתן להוסיף, לערוך ולהסיר פריטים")
            var joining = false
            action("הצטרפי לרשימה") {
                if (!joining) viewLifecycleOwner.lifecycleScope.launch {
                    joining = true
                    repo.joinList(token).onSuccess { id ->
                        nav.navigate(R.id.action_joinList_to_listEditor, Bundle().apply { putString("listId", id) })
                    }.onFailure { status.text = "לא ניתן להצטרף. בדקי אם הצטרפת כבר או אם הקישור בוטל." }
                    joining = false
                }
            }
            action("לא עכשיו") { nav.popBackStack() }
        }
    }
}
