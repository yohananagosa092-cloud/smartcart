package com.smartcart.app.ui

import com.smartcart.app.ui.sharing.inviteTokenFrom
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** משימה 53: בדיקות לקריאת קוד ההזמנה מקישור (inviteTokenFrom). */
class InviteLinkTest {

    /** הפרויקט של הבדיקות. הקישור התקין הוא https://smartcart-3410a.web.app/join/{token}. */
    private val project = "smartcart-3410a"

    /** קישור תקין מחזיר את הקוד שבסוף הקישור. */
    @Test
    fun validLinkGivesToken() {
        assertEquals("Ab3_x-9Kq", inviteTokenFrom("https://smartcart-3410a.web.app/join/Ab3_x-9Kq", project))
    }

    /** רווחים מסביב (למשל בהדבקה) וסלאש בסוף לא מפריעים. */
    @Test
    fun spacesAndTrailingSlashAreAllowed() {
        assertEquals("abcdefgh", inviteTokenFrom("  https://smartcart-3410a.web.app/join/abcdefgh/ ", project))
    }

    /** קישור של אתר אחר, או של פרויקט Firebase אחר, נדחה. */
    @Test
    fun otherHostIsRejected() {
        assertNull(inviteTokenFrom("https://evil.com/join/abcdefgh", project))
        assertNull(inviteTokenFrom("https://other-project.web.app/join/abcdefgh", project))
        assertNull(inviteTokenFrom("https://smartcart-3410a.web.app.evil.com/join/abcdefgh", project))
    }

    /** רק https. קישור http נדחה. */
    @Test
    fun httpIsRejected() {
        assertNull(inviteTokenFrom("http://smartcart-3410a.web.app/join/abcdefgh", project))
    }

    /** נתיב שאינו בדיוק /join/{token} נדחה. */
    @Test
    fun wrongPathIsRejected() {
        assertNull(inviteTokenFrom("https://smartcart-3410a.web.app/abcdefgh", project))
        assertNull(inviteTokenFrom("https://smartcart-3410a.web.app/join/", project))
        assertNull(inviteTokenFrom("https://smartcart-3410a.web.app/join/abcdefgh/extra", project))
        assertNull(inviteTokenFrom("https://smartcart-3410a.web.app/share/abcdefgh", project))
    }

    /** קוד קצר מדי, ארוך מדי או עם תווים אסורים נדחה. */
    @Test
    fun badTokenIsRejected() {
        assertNull(inviteTokenFrom("https://smartcart-3410a.web.app/join/short", project))
        assertNull(inviteTokenFrom("https://smartcart-3410a.web.app/join/" + "a".repeat(129), project))
        assertNull(inviteTokenFrom("https://smartcart-3410a.web.app/join/abc%20defgh", project))
        assertNull(inviteTokenFrom("https://smartcart-3410a.web.app/join/abc.defgh", project))
    }

    /** טקסט שאינו קישור, או קישור ריק, מחזיר null ולא קורס. */
    @Test
    fun notALinkGivesNull() {
        assertNull(inviteTokenFrom("סתם טקסט", project))
        assertNull(inviteTokenFrom("", project))
        assertNull(inviteTokenFrom(null, project))
        assertNull(inviteTokenFrom("https://smartcart-3410a.web.app/join/abcdefgh", null))
    }
}
