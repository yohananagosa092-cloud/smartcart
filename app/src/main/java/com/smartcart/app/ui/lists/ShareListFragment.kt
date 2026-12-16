package com.smartcart.app.ui.lists

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import androidx.lifecycle.lifecycleScope
import com.smartcart.app.data.ServiceLocator
import com.smartcart.app.ui.components.FlowScreen
import kotlinx.coroutines.launch

class ShareListFragment : FlowScreen("שיתוף רשימה") {
    private val sharing get() = ServiceLocator.sharingRepository
    override fun render() {
        content.removeAllViews()
        label("מה יוכלו המשתתפות לעשות?")
        action("צפייה בלבד") { link("VIEWER") }
        action("שינוי ועריכה") { link("EDITOR") }
    }

    private fun link(role: String, renew: Boolean = false) {
        content.removeAllViews()
        label(if (role == "VIEWER") "צפייה בלבד" else "שינוי ועריכה", true)
        viewLifecycleOwner.lifecycleScope.launch {
            val status = label("מכינה קישור…")
            val revoked = !renew || sharing.revoke(listId, role).isSuccess
            val url = if (revoked) sharing.invitation(listId, role).getOrNull() else null
            if (url == null) {
                status.text = "לא ניתן ליצור קישור. בדקי את החיבור ואת הרשאות השיתוף."
                action("נסי שוב") { link(role, renew && !revoked) }
            } else {
                status.text = url
                status.setTextIsSelectable(true)
                action("העתקת קישור") {
                    requireContext().getSystemService(ClipboardManager::class.java)
                        .setPrimaryClip(ClipData.newPlainText("SmartCart", url))
                }
                action("שיתוף קישור") {
                    startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, url)
                    }, "שיתוף הרשימה"))
                }
                action("ביטול הקישור ויצירת קישור חדש") { link(role, true) }
            }
            action("בחירת הרשאה אחרת") { render() }
        }
    }
}
