package com.smartcart.app.viewmodel.lists

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.smartcart.app.data.AppException
import com.smartcart.app.data.ErrorCode
import com.smartcart.app.data.ServiceLocator
import com.smartcart.app.data.model.ListItem
import com.smartcart.app.data.model.Role
import com.smartcart.app.data.model.ShoppingList
import com.smartcart.app.data.repository.ItemRepository
import com.smartcart.app.data.repository.ListRepository
import com.smartcart.app.data.repository.SharingRepository
import com.smartcart.app.viewmodel.initialsOf
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

/**
 * כל מה שמסך 10 צריך כדי להציג את עצמו, באובייקט אחד.
 * המסך מאזין לו ומתעדכן בכל שינוי, גם כשמשתתפת אחרת משנה את הרשימה.
 */
data class ListEditorState(
    /** שם הרשימה (רכיב 1). */
    val name: String = "",
    /** האם המשתמשת היא בעלת הרשימה. רק לה מוצגים שינוי השם, המחיקה והשיתוף (רכיבים 1, 2). */
    val isOwner: Boolean = false,
    /** האם מותר למשתמשת לשנות פריטים: בעלת הרשימה או משתתפת בתפקיד עריכה (לא צפייה בלבד). */
    val canEdit: Boolean = false,
    /** כמה משתתפות יש ברשימה, כולל בעלת הרשימה. */
    val memberCount: Int = 0,
    /** הפריטים ברשימה, לפי סדר ההוספה. */
    val items: List<ListItem> = emptyList(),
    /** ראשי התיבות של המשתתפות ברשימה (רכיב 4). */
    val memberInitials: List<String> = emptyList(),
    /** התקציב מההשוואה האחרונה, אם היא בוצעה לפי תקציב (רכיב 3). אחרת null, ורכיב התקציב לא מוצג. */
    val budget: Int? = null,
    /** כמה נשאר מהתקציב ברשת הזולה, בשקלים (מספר שלילי = חריגה). null כשאין תקציב. */
    val budgetLeft: Double? = null,
    /** true כששינוי השם נדחה כי השם אינו באורך 1 עד 40 תווים. */
    val nameError: Boolean = false,
    /** true כשהרשימה לא קיימת יותר (נמחקה, או שהמשתמשת הוסרה ממנה). המסך חוזר אחורה. */
    val closed: Boolean = false,
    /**
     * משימה 59: true כשהמסך נסגר כי המשתמשת איבדה את הגישה לרשימה (הוסרה ממנה, או שבעלת הרשימה מחקה אותה).
     * אז המסך מציג הודעה. כשהמשתמשת מחקה בעצמה את הרשימה, אין הודעה.
     */
    val accessLost: Boolean = false,
    /** קוד שגיאה אם פעולה נכשלה. */
    val error: ErrorCode? = null,
) {
    /** "השווי בין רשתות" פעיל כשיש ברשימה פריט אחד לפחות (רכיב 8). */
    val canCompare: Boolean get() = items.isNotEmpty()
}

/**
 * ה-ViewModel של מסך 10 · עריכת רשימה (משימה 27).
 * מאזין לרשימה ולפריטים בזמן אמת (משימה 21), ומאפשר לשנות כמות, להוסיף הערה ולהסיר פריט.
 * בעלת הרשימה יכולה גם לשנות את שם הרשימה ולמחוק אותה.
 *
 * ה-Repositories מתקבלים מבחוץ, כדי שבבדיקות אפשר יהיה לתת להם נתוני דמה.
 * באפליקציה עצמה הם מגיעים מ-ServiceLocator (ערך ברירת המחדל).
 */
class ListEditorViewModel(
    private val lists: ListRepository = ServiceLocator.listRepository,
    private val items: ItemRepository = ServiceLocator.itemRepository,
    private val sharing: SharingRepository = ServiceLocator.sharingRepository,
) : ViewModel() {

    /** כותרת המסך. _title אפשר לשנות רק מתוך ה-ViewModel; המסך מקבל את title, שאפשר רק לקרוא. */
    private val _title = MutableLiveData("10 · עריכת רשימה")
    val title: LiveData<String> = _title

    /** כל מצב המסך. המסך "מאזין" ל-state (LiveData) ומצייר את עצמו מחדש בכל שינוי. */
    private val _state = MutableLiveData(ListEditorState())
    val state: LiveData<ListEditorState> = _state

    /** המזהה של הרשימה הפתוחה. null עד שהמסך קורא ל-load. */
    private var listId: String? = null

    /** המזהה של המשתמשת המחוברת, נשמר בטעינה. לפיו יודעים אם היא בעלת הרשימה. */
    private var myUid: String? = null

    /** true מרגע שהמשתמשת לחצה "מחיקה", כדי שהסגירה שאחריה לא תוצג כ"איבדת גישה". */
    private var deletingByMe = false

    /** המשתתפות שכבר נטענו, כדי לטעון אותן מחדש רק כשמשתתפת מצטרפת או מוסרת. */
    private var loadedMemberUids: List<String>? = null

    /** המצב הנוכחי של המסך (או מצב התחלתי, אם עוד אין). כל עדכון משנה עותק שלו. */
    private fun current() = _state.value ?: ListEditorState()

    /** מתחילה להאזין לרשימה ולפריטים שלה. כל שינוי ב-Firestore מגיע לכאן ומעדכן את המסך. */
    fun load(listId: String) {
        if (this.listId == listId) return // כבר מאזינים (למשל אחרי סיבוב המסך)
        this.listId = listId
        myUid = lists.currentUid()
        viewModelScope.launch {
            lists.observeList(listId)
                .catch { e -> fail(e) }
                .collect { list -> onListChanged(list) }
        }
        viewModelScope.launch {
            items.observeItems(listId)
                .catch { e -> fail(e) }
                .collect { listItems -> _state.value = current().copy(items = listItems) }
        }
    }

    /** בורר הכמות (רכיב 5). כמות מחוץ לטווח 1 עד 999 לא נשלחת, והכפתור המתאים מושבת במסך. */
    fun changeQuantity(item: ListItem, quantity: Int) {
        if (quantity !in MIN_QUANTITY..MAX_QUANTITY) return
        val id = listId ?: return
        viewModelScope.launch { items.changeQuantity(id, item, quantity).onFailure { fail(it) } }
    }

    /** כפתור + בבורר הכמות: מגדיל ב-1 (עד 999). */
    fun increase(item: ListItem) = changeQuantity(item, item.quantity + 1)

    /** כפתור − בבורר הכמות: מקטין ב-1 (לא פחות מ-1; להסרה מחליקים את השורה). */
    fun decrease(item: ListItem) = changeQuantity(item, item.quantity - 1)

    /** הערה חופשית לפריט (רכיב 6), למשל "ללא לקטוז". */
    fun changeNote(item: ListItem, note: String) {
        val id = listId ?: return
        viewModelScope.launch { items.changeNote(id, item, note).onFailure { fail(it) } }
    }

    /** הסרת פריט, אחרי החלקת השורה (רכיב 6). */
    fun removeItem(item: ListItem) {
        val id = listId ?: return
        viewModelScope.launch { items.removeItem(id, item.id).onFailure { fail(it) } }
    }

    /** שינוי שם הרשימה (רכיב 1). בעלת הרשימה בלבד. */
    fun rename(name: String) {
        val id = listId ?: return
        if (!current().isOwner) return
        if (name.trim().length !in MIN_NAME..MAX_NAME) {
            _state.value = current().copy(nameError = true)
            return
        }
        _state.value = current().copy(nameError = false, error = null)
        viewModelScope.launch { lists.renameList(id, name).onFailure { fail(it) } }
    }

    /** מחיקת הרשימה מהתפריט ⋮ (רכיב 1). בעלת הרשימה בלבד. אחרי המחיקה המסך נסגר. */
    fun deleteList() {
        val id = listId ?: return
        if (!current().isOwner) return
        deletingByMe = true
        viewModelScope.launch {
            lists.deleteList(id)
                .onSuccess { _state.value = current().copy(closed = true) }
                .onFailure { deletingByMe = false; fail(it) }
        }
    }

    /** המסך קורא לזה אחרי שהציג את הודעת השגיאה. */
    fun onErrorShown() {
        _state.value = current().copy(error = null)
    }

    /**
     * נקרא בכל פעם שהרשימה משתנה ב-Firestore (שם, תוצאת השוואה, משתתפות).
     * null = הרשימה לא קיימת יותר, והמסך נסגר.
     */
    private fun onListChanged(list: ShoppingList?) {
        if (list == null) { // הרשימה נמחקה
            closeScreen()
            return
        }
        // משימה 59: הרשימה קיימת, אבל אני כבר לא ברשימת המשתתפות (בעלת הרשימה הסירה אותי)
        if (myUid != null && myUid !in list.memberUids) {
            closeScreen()
            return
        }
        val isOwner = myUid != null && list.ownerUid == myUid
        val budget = list.lastBudget
        val total = list.lastCheapestTotal
        _state.value = current().copy(
            name = list.name,
            isOwner = isOwner,
            canEdit = isOwner || current().canEdit,
            memberCount = list.memberUids.size,
            budget = budget,
            // החישוב באגורות, כדי למנוע שגיאות עיגול
            budgetLeft = if (budget != null && total != null) (budget * 100L - Math.round(total * 100)) / 100.0 else null,
        )
        if (list.memberUids != loadedMemberUids) {
            loadedMemberUids = list.memberUids
            loadMembers(list.id)
        }
    }

    /** טוענת את המשתתפות ברשימה ומחשבת את ראשי התיבות שלהן (רכיב 4). */
    private fun loadMembers(listId: String) {
        viewModelScope.launch {
            sharing.members(listId)
                .onSuccess { members ->
                    val mine = members.firstOrNull { it.uid == myUid }?.role
                    _state.value = current().copy(
                        memberInitials = members.map { initialsOf(it.displayName) },
                        canEdit = current().isOwner || mine == Role.EDITOR,
                    )
                }
                .onFailure { fail(it) }
        }
    }

    /**
     * משימה 59: סוגרת את המסך. אם המשתמשת לא מחקה את הרשימה בעצמה, היא איבדה גישה,
     * והמסך יציג לה הודעה. פעם אחת בלבד, גם אם גם הרשימה וגם הפריטים מודיעים על כך.
     */
    private fun closeScreen() {
        if (current().closed) return
        _state.value = current().copy(closed = true, accessLost = !deletingByMe, error = null)
    }

    /**
     * שומרת במצב את קוד השגיאה, כדי שהמסך יציג הודעה. שגיאה לא מוכרת נחשבת שגיאת רשת.
     * NOT_MEMBER = Firebase חסם את הקריאה כי המשתמשת כבר לא משתתפת ברשימה (משימה 59), ואז המסך נסגר.
     */
    private fun fail(e: Throwable) {
        val code = (e as? AppException)?.code
        if (code == ErrorCode.NOT_MEMBER) {
            closeScreen()
            return
        }
        _state.value = current().copy(error = code ?: ErrorCode.NETWORK_ERROR)
    }

    companion object {
        /** כמות: 1 עד 999 (רכיב 5). */
        const val MIN_QUANTITY = 1
        const val MAX_QUANTITY = 999

        /** שם הרשימה: 1 עד 40 תווים (מסך 08). */
        const val MIN_NAME = 1
        const val MAX_NAME = 40
    }
}
