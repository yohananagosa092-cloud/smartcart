package com.smartcart.app.ui.lists

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import androidx.lifecycle.lifecycleScope
import com.smartcart.app.data.ServiceLocator
import com.smartcart.app.ui.components.FlowScreen
import kotlinx.coroutines.launch

/** מסך 15 · שיתוף רשימה: קישור הזמנה אחד לרשימה; כל מי שמצטרפת דרכו יכולה לערוך (האפיון, 6.8). */
class ShareListFragment : FlowScreen("שיתוף רשימה") {
    private val sharing get() = ServiceLocator.sharingRepository

    /** מציג מיד את קישור ההזמנה של הרשימה. */
    override fun render() = link(EDITOR)

    /** יוצר או מחזיר את הקישור; [renew] מבטל את הקישור הקודם ויוצר חדש. */
    private fun link(role: String, renew: Boolean = false) {
        content.removeAllViews()
        label("כל מי שמצטרפת בקישור יכולה להוסיף, לערוך ולהסיר פריטים", true)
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
        }
    }

    private companion object {
        /** התפקיד היחיד שקישור הזמנה נותן. */
        const val EDITOR = "EDITOR"
    }
}
