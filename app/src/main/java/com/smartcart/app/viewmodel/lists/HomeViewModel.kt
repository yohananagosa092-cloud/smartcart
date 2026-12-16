package com.smartcart.app.viewmodel.lists

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.smartcart.app.data.AppException
import com.smartcart.app.data.ErrorCode
import com.smartcart.app.data.ServiceLocator
import com.smartcart.app.data.model.ChainId
import com.smartcart.app.data.repository.ListRepository
import com.smartcart.app.data.repository.UserRepository
import com.smartcart.app.viewmodel.initialsOf
import kotlinx.coroutines.launch

/** הרשימה שעודכנה לאחרונה, כפי שהיא מוצגת במסך הבית (רכיב 3). */
data class LatestList(
    /** המזהה של הרשימה, כדי שלחיצה עליה תפתח אותה במסך 10. */
    val id: String,
    /** שם הרשימה. */
    val name: String,
    /** הרשת הזולה מההשוואה האחרונה, או null אם הרשימה עוד לא הושוותה. */
    val cheapestChain: ChainId?,
    /** הסכום ברשת הזולה מההשוואה האחרונה, בשקלים. */
    val cheapestTotal: Double?,
    /** כמה פריטים יש ברשימה. */
    val itemCount: Int = 0,
)

/**
 * כל מה שמסך 06 צריך כדי להציג את עצמו, באובייקט אחד.
 * המסך מאזין לו ומתעדכן בכל שינוי.
 */
data class HomeState(
    /** true בזמן הטעינה. */
    val loading: Boolean = false,
    /** השם המלא של המשתמשת, לברכה "שלום ...". */
    val displayName: String = "",
    /** ראשי התיבות בתמונת הפרופיל (רכיב 1). */
    val initials: String = "",
    /** "שיצרתי": מספר הרשימות שבבעלות המשתמשת. */
    val createdCount: Int = 0,
    /** "שיתפתי": מתוכן, רשימות שיש בהן משתתפת נוספת אחת לפחות. */
    val sharedCount: Int = 0,
    /** "פרטיות": מתוכן, רשימות בלי משתתפות נוספות. תמיד שיצרתי = שיתפתי + פרטיות. */
    val privateCount: Int = 0,
    /** הרשימה שעודכנה לאחרונה, או null אם עוד אין לה רשימות. */
    val latestList: LatestList? = null,
    /** קוד שגיאה אם הטעינה נכשלה. */
    val error: ErrorCode? = null,
)

/**
 * ה-ViewModel של מסך 06 · מסך הבית (משימה 27).
 * מציג מונים של הרשימות שהמשתמשת יצרה, ואת הרשימה שעודכנה לאחרונה עם תוצאת ההשוואה האחרונה שלה.
 *
 * ה-Repositories מתקבלים מבחוץ, כדי שבבדיקות אפשר יהיה לתת להם נתוני דמה.
 * באפליקציה עצמה הם מגיעים מ-ServiceLocator (ערך ברירת המחדל).
 */
class HomeViewModel(
    private val lists: ListRepository = ServiceLocator.listRepository,
    private val users: UserRepository = ServiceLocator.userRepository,
) : ViewModel() {

    /** כותרת המסך. _title אפשר לשנות רק מתוך ה-ViewModel; המסך מקבל את title, שאפשר רק לקרוא. */
    private val _title = MutableLiveData("06 · מסך הבית")
    val title: LiveData<String> = _title

    /** כל מצב המסך. המסך "מאזין" ל-state (LiveData) ומצייר את עצמו מחדש בכל שינוי. */
    private val _state = MutableLiveData(HomeState())
    val state: LiveData<HomeState> = _state

    /** המצב הנוכחי של המסך (או מצב התחלתי, אם עוד אין). */
    private fun current() = _state.value ?: HomeState()

    /**
     * טוענת את הנתונים. המסך קורא לזה בכל פעם שהוא מוצג (onResume),
     * כדי שהמונים יתעדכנו אחרי שהמשתמשת יצרה, שיתפה או מחקה רשימה.
     */
    fun load() {
        if (current().loading) return
        _state.value = current().copy(loading = true, error = null)
        viewModelScope.launch {
            val user = users.currentUser().getOrNull()
            lists.ownedLists()
                .onSuccess { owned ->
                    // רשימה "משותפת" אם יש בה עוד משתתפת מלבד בעלת הרשימה
                    val shared = owned.count { it.memberUids.size > 1 }
                    // ownedLists כבר ממוינת מהחדשה לישנה לפי זמן העדכון
                    val latest = owned.firstOrNull()?.let {
                        LatestList(it.id, it.name, it.lastCheapestChain, it.lastCheapestTotal, it.itemCount)
                    }
                    val name = user?.displayName.orEmpty()
                    _state.value = HomeState(
                        displayName = name,
                        initials = initialsOf(name),
                        createdCount = owned.size,
                        sharedCount = shared,
                        privateCount = owned.size - shared,
                        latestList = latest,
                    )
                }
                .onFailure { e ->
                    val code = (e as? AppException)?.code
                    _state.value = current().copy(loading = false, error = code ?: ErrorCode.NETWORK_ERROR)
                }
        }
    }
}
