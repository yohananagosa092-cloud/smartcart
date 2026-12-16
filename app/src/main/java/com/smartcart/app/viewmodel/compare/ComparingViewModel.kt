package com.smartcart.app.viewmodel.compare

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.smartcart.app.data.AppException
import com.smartcart.app.data.ErrorCode
import com.smartcart.app.data.ServiceLocator
import com.smartcart.app.data.model.Comparison
import com.smartcart.app.data.model.ComparisonMode
import com.smartcart.app.data.model.ComparisonStatus
import com.smartcart.app.data.repository.ComparisonRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * כל מה שמסך 12 צריך כדי להציג את עצמו, באובייקט אחד.
 * המסך מאזין לו ומתעדכן בכל שינוי.
 */
data class ComparingState(
    /** השלב שהשרת נמצא בו: 0 עוד לא התחיל, 1–4 השלבים, 5 הסתיים. */
    val step: Int = 0,
    /** המזהה של השוואה שהסתיימה. כשהוא מתמלא, המסך עובר למסך 13 (התוצאות). */
    val doneComparisonId: String? = null,
    /** קוד שגיאה כשההשוואה נכשלה או לקחה יותר מדי זמן. המסך מציג הודעה וכפתור "נסי שוב". */
    val error: ErrorCode? = null,
) {
    /** כמה מארבעת השלבים כבר הסתיימו. בשלב 3, למשל, הסתיימו שלבים 1 ו-2. */
    val completedSteps: Int get() = (step - 1).coerceIn(0, STEPS.size)

    companion object {
        /** ארבעת שלבי החישוב שמוצגים במסך 12, לפי הסדר שבו השרת מבצע אותם. */
        val STEPS = listOf(
            "קריאת הרשימה",
            "שליפת המחירים מהקטלוג",
            "חישוב עלות הסל בכל רשת",
            "שמירת התוצאה",
        )
    }
}

/**
 * ה-ViewModel של מסך 12 · חישוב ההשוואה (משימה 40).
 * קודם מתחיל להאזין למסמך ההשוואה, ורק אחר כך קורא לשרת, כדי לא לפספס אף שלב.
 *
 * ה-Repository מתקבל מבחוץ, כדי שבבדיקות אפשר יהיה לתת לו נתוני דמה.
 */
class ComparingViewModel(
    private val comparisons: ComparisonRepository = ServiceLocator.comparisonRepository,
) : ViewModel() {

    private val _title = MutableLiveData("12 · חישוב ההשוואה")
    val title: LiveData<String> = _title

    /** כל מצב המסך. המסך "מאזין" ל-state (LiveData) ומצייר את עצמו מחדש בכל שינוי. */
    private val _state = MutableLiveData(ComparingState())
    val state: LiveData<ComparingState> = _state

    /** הרשימה וההשוואה הנוכחית. null עד שהמסך קורא ל-start. */
    private var listId: String? = null
    private var comparisonId: String? = null

    /** סוג ההשוואה והתקציב, כדי ש"נסי שוב" ייצור השוואה זהה. מגיעים מהמסמך. */
    private var mode = ComparisonMode.LIST
    private var budget: Int? = null

    /** שלוש העבודות שרצות במקביל: האזנה, קריאה לשרת ושעון של 30 שניות. */
    private var jobs: List<Job> = emptyList()

    private fun current() = _state.value ?: ComparingState()

    /** המסך קורא לזה כשהוא נפתח, עם הרשימה וההשוואה שמסך 11 יצר. */
    fun start(listId: String, comparisonId: String, initialBudget: Int = 0) {
        if (this.listId == listId && this.comparisonId != null) return
        budget = initialBudget.takeIf { it > 0 }
        mode = if (budget == null) ComparisonMode.LIST else ComparisonMode.BUDGET
        if (this.comparisonId == comparisonId) return // כבר התחיל (למשל אחרי סיבוב המסך)
        this.listId = listId
        run(comparisonId)
    }

    /** "נסי שוב": יוצרת השוואה חדשה עם אותם סוג ותקציב ומתחילה מההתחלה. */
    fun retry() {
        if (current().error == null) return
        val id = listId ?: return
        _state.value = ComparingState() // מנקים את השגיאה ואת השלבים
        viewModelScope.launch {
            comparisons.createComparison(id, mode, budget)
                .onSuccess { newId -> run(newId) }
                .onFailure { e -> fail((e as? AppException)?.code ?: ErrorCode.NETWORK_ERROR) }
        }
    }

    /** המסך קורא לזה אחרי המעבר למסך 13, כדי שחזרה אחורה לא תפתח אותו שוב. */
    fun onNavigated() {
        _state.value = current().copy(doneComparisonId = null)
    }

    /** מאזינה להשוואה, קוראת לשרת ומפעילה שעון. מה שקורה ראשון קובע. */
    private fun run(comparisonId: String) {
        val listId = listId ?: return
        this.comparisonId = comparisonId
        jobs.forEach { it.cancel() } // מפסיקים להאזין להשוואה הקודמת, אם הייתה

        // 1. האזנה: בכל שלב חדש המסך מתעדכן
        val listen = viewModelScope.launch(start = CoroutineStart.LAZY) {
            comparisons.observeComparison(comparisonId).catch { fail(ErrorCode.NETWORK_ERROR) }.collect { comparison ->
                if (comparison != null) onUpdate(comparison)
            }
        }
        // 2. קריאה לשרת: מתחילה רק אחרי שההאזנה כבר רצה
        val call = viewModelScope.launch(start = CoroutineStart.LAZY) {
            comparisons.runComparison(listId, comparisonId)
                .onFailure { e -> fail((e as? AppException)?.code ?: ErrorCode.COMPARISON_FAILED) }
        }
        // 3. שעון: אם אחרי 30 שניות אין תוצאה, מציגים שגיאה (מסך 12, רכיב 1)
        val timer = viewModelScope.launch(start = CoroutineStart.LAZY) {
            delay(TIMEOUT_MS)
            if (current().doneComparisonId == null) fail(ErrorCode.COMPARISON_TIMEOUT)
        }
        jobs = listOf(listen, call, timer)
        jobs.forEach { it.start() }
    }

    /** גרסה חדשה של מסמך ההשוואה הגיעה מהשרת. */
    private fun onUpdate(comparison: Comparison) {
        mode = comparison.mode
        budget = comparison.budget
        when (comparison.status) {
            ComparisonStatus.DONE -> {
                jobs.forEach { it.cancel() } // סיימנו: אין צורך להאזין או לספור זמן
                _state.value = current().copy(step = comparison.step, doneComparisonId = comparison.id)
            }
            ComparisonStatus.FAILED -> fail(ErrorCode.COMPARISON_FAILED)
            else -> _state.value = current().copy(step = comparison.step)
        }
    }

    /** ההשוואה נכשלה: עוצרים הכול ומציגים שגיאה. שגיאה ראשונה נשארת, כדי שלא תוחלף בכללית. */
    private fun fail(code: ErrorCode) {
        jobs.forEach { it.cancel() }
        if (current().error == null) _state.value = current().copy(error = code)
    }

    companion object {
        /** אחרי כמה זמן בלי תוצאה מציגים שגיאה: 30 שניות (מסך 12). */
        const val TIMEOUT_MS = 30_000L
    }
}
