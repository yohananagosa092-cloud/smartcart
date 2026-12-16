package com.smartcart.app.viewmodel.compare

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.smartcart.app.data.AppException
import com.smartcart.app.data.ErrorCode
import com.smartcart.app.data.ServiceLocator
import com.smartcart.app.data.model.ComparisonMode
import com.smartcart.app.data.repository.ComparisonRepository
import com.smartcart.app.data.repository.ListRepository
import kotlinx.coroutines.launch

/**
 * כל מה שמסך 11 צריך כדי להציג את עצמו, באובייקט אחד.
 * המסך מאזין לו ומתעדכן בכל שינוי.
 */
data class ComparisonTypeState(
    /** לפי רשימת הקניות או לפי תקציב. */
    val mode: ComparisonMode = ComparisonMode.LIST,
    /** מה שהמשתמשת הקלידה בשדה התקציב. */
    val budgetText: String = "",
    /** true כשהוקלד סכום שאינו מספר שלם בין 1 ל-10,000; המסך מציג הודעת שגיאה. */
    val budgetError: Boolean = false,
    /** האם הכפתור "התחילי השוואה" פעיל. */
    val canStart: Boolean = true,
    /** true בזמן שההשוואה מתחילה. */
    val loading: Boolean = false,
    /** המזהה של ההשוואה שהתחילה. כשהוא מתמלא, המסך עובר למסך 12. */
    val comparisonId: String? = null,
    /** קוד שגיאה אם ההשוואה לא התחילה (למשל LIST_EMPTY). */
    val error: ErrorCode? = null,
) {
    /** שדה התקציב מוצג רק בהשוואה לפי תקציב. */
    val budgetVisible: Boolean get() = mode == ComparisonMode.BUDGET
}

/**
 * ה-ViewModel של מסך 11 · סוג ההשוואה (משימה 27).
 * המשתמשת בוחרת השוואה לפי רשימת הקניות או לפי תקציב, ומתחילה את ההשוואה.
 *
 * ה-Repositories מתקבלים מבחוץ, כדי שבבדיקות אפשר יהיה לתת להם נתוני דמה.
 * באפליקציה עצמה הם מגיעים מ-ServiceLocator (ערך ברירת המחדל).
 */
class ComparisonTypeViewModel(
    private val lists: ListRepository = ServiceLocator.listRepository,
    private val comparisons: ComparisonRepository = ServiceLocator.comparisonRepository,
) : ViewModel() {

    /** כותרת המסך. _title אפשר לשנות רק מתוך ה-ViewModel; המסך מקבל את title, שאפשר רק לקרוא. */
    private val _title = MutableLiveData("11 · סוג ההשוואה")
    val title: LiveData<String> = _title

    /** כל מצב המסך. המסך "מאזין" ל-state (LiveData) ומצייר את עצמו מחדש בכל שינוי. */
    private val _state = MutableLiveData(ComparisonTypeState())
    val state: LiveData<ComparisonTypeState> = _state

    /** הסכומים הנפוצים שמוצגים מתחת לשדה (רכיב 3 במסך). */
    val quickAmounts = listOf(150, 250, 400, 600)

    /** המזהה של הרשימה שמשווים. null עד שהמסך קורא ל-load. */
    private var listId: String? = null

    /** המצב הנוכחי של המסך (או מצב התחלתי, אם עוד אין). כל פעולה משנה עותק שלו. */
    private fun current() = _state.value ?: ComparisonTypeState()

    /**
     * טוענת את הרשימה. ברירת המחדל היא הבחירה מההשוואה הקודמת ברשימה:
     * אם בפעם הקודמת הושווה לפי תקציב, מוצגים שוב "לפי תקציב" והסכום הקודם.
     */
    val listSummary = MutableLiveData<com.smartcart.app.data.model.ShoppingList>()
    private var edited = false

    fun load(listId: String, preferBudget: Boolean = false) {
        if (this.listId == listId) return // כבר נטען (למשל אחרי סיבוב המסך)
        this.listId = listId
        if (preferBudget) _state.value = current().copy(mode = ComparisonMode.BUDGET, canStart = false)
        viewModelScope.launch {
            val list = lists.getList(listId).getOrNull() ?: return@launch
            listSummary.value = list
            val lastBudget = list.lastBudget ?: return@launch
            if (edited || current().loading || current().comparisonId != null) return@launch
            update(current().copy(mode = ComparisonMode.BUDGET, budgetText = lastBudget.toString()))
        }
    }

    /** לחיצה על "לפי רשימת הקניות" או "לפי תקציב" (רכיב 1). */
    fun chooseMode(mode: ComparisonMode) = update(current().copy(mode = mode))

    /** נקרא בכל הקלדה בשדה התקציב (רכיב 2). רווחים בהתחלה ובסוף נמחקים. */
    fun onBudgetTyped(text: String) = update(current().copy(budgetText = text.trim()))

    /** לחיצה על אחד הסכומים הנפוצים (רכיב 3): ממלאת את שדה התקציב בסכום הזה. */
    fun chooseQuickAmount(amount: Int) = update(current().copy(budgetText = amount.toString()))

    /**
     * "התחילי השוואה": יוצרת מסמך השוואה ועוברת למסך 12.
     * משימה 40: את compareBasket מסך 12 קורא, אחרי שהוא כבר מאזין לשלבים.
     */
    fun start() {
        val id = listId ?: return
        val s = current()
        if (!s.canStart || s.loading) return
        _state.value = s.copy(loading = true, error = null)
        viewModelScope.launch {
            val budget = if (s.mode == ComparisonMode.BUDGET) s.budgetText.toIntOrNull() else null
            comparisons.createComparison(id, s.mode, budget)
                .onSuccess { comparisonId -> _state.value = current().copy(loading = false, comparisonId = comparisonId) }
                .onFailure { e ->
                    val code = (e as? AppException)?.code
                    _state.value = current().copy(loading = false, error = code ?: ErrorCode.NETWORK_ERROR)
                }
        }
    }

    /** המסך קורא לזה אחרי המעבר למסך 12, כדי שחזרה אחורה לא תפתח אותו שוב. */
    fun onNavigated() {
        _state.value = current().copy(comparisonId = null)
    }

    /** מחשבת מחדש את השגיאה ואת מצב הכפתור, אחרי כל שינוי. */
    private fun update(s: ComparisonTypeState) {
        edited = true
        val budget = s.budgetText.toIntOrNull()
        val validBudget = budget != null && budget in MIN_BUDGET..MAX_BUDGET
        val isBudget = s.mode == ComparisonMode.BUDGET
        _state.value = s.copy(
            // שגיאה מוצגת רק אחרי שהוקלד משהו; שדה ריק רק משבית את הכפתור
            budgetError = isBudget && s.budgetText.isNotEmpty() && !validBudget,
            canStart = !isBudget || validBudget,
        )
    }

    companion object {
        /** תקציב: מספר שלם בשקלים, בטווח 1 עד 10,000 (מסך 11, רכיב 2). */
        const val MIN_BUDGET = 1
        const val MAX_BUDGET = 10_000
    }
}
