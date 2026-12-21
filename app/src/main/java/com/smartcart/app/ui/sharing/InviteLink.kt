package com.smartcart.app.ui.sharing

import java.net.URI
import java.net.URISyntaxException

/** קוד הזמנה תקין: 8 עד 128 תווים, רק אותיות באנגלית, ספרות, מקף וקו תחתון. */
private val TOKEN = Regex("[a-zA-Z0-9_-]{8,128}")

/**
 * משימה 53: בודקת שהקישור הוא קישור הזמנה של הפרויקט שלנו, ומחזירה את קוד ההזמנה שבו.
 * מקבלים רק https://{project}.web.app/join/{token}. כל קישור אחר (אתר אחר, נתיב אחר,
 * קוד עם תווים אסורים) מחזיר null, כדי שקישור זדוני לא יגיע למסך ההצטרפות.
 * הפונקציה לא תלויה ב-Android, ולכן אפשר לבדוק אותה בבדיקת JUnit רגילה.
 */
fun inviteTokenFrom(link: String?, project: String?): String? {
    if (link.isNullOrBlank() || project.isNullOrBlank()) return null
    val uri = try {
        URI(link.trim())
    } catch (e: URISyntaxException) {
        return null
    }
    if (uri.scheme != "https" || uri.host != "$project.web.app") return null
    // הנתיב חייב להיות בדיוק /join/{token}, בלי חלקים נוספים
    val parts = uri.path.orEmpty().split('/').filter { it.isNotEmpty() }
    if (parts.size != 2 || parts[0] != "join") return null
    return parts[1].takeIf { it.matches(TOKEN) }
}
