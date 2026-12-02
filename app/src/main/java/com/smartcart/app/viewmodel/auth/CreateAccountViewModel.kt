package com.smartcart.app.viewmodel.auth

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.smartcart.app.data.AppException
import com.smartcart.app.data.ErrorCode
import com.smartcart.app.data.ServiceLocator
import com.smartcart.app.data.auth.AuthRepository
import kotlinx.coroutines.launch

/** מד חוזק הסיסמה במסך 01 (רכיב 3). המד רק מציג; החובה היחידה היא 8 תווים לפחות. */
enum class PasswordStrength { WEAK, MEDIUM, STRONG }

/**
 * כל מה שמסך 01 צריך כדי להציג את עצמו, באובייקט אחד.
 * המסך מאזין לו ומתעדכן בכל שינוי.
 */
data class CreateAccountState(
    /** מה שהוקלד בשדה השם המלא (רכיב 1). */
    val name: String = "",
    /** מה שהוקלד בשדה המייל (רכיב 2). */
    val email: String = "",
    /** מה שהוקלד בשדה הסיסמה (רכיב 3). */
    val password: String = "",
    /** תיבת הסימון "אני מסכימה לתנאי השימוש" (רכיב 4). */
    val termsAccepted: Boolean = false,
    /** true כשהשם אינו באורך 2 עד 40 תווים; המסך מציג הודעה מתחת לשדה. */
    val nameError: Boolean = false,
    /** true כשהכתובת אינה כתובת דוא״ל תקינה. */
    val emailError: Boolean = false,
    /** true כשהסיסמה קצרה מ-8 תווים. */
    val passwordError: Boolean = false,
    /** החוזק של הסיסמה שהוקלדה, למד החוזק. */
    val passwordStrength: PasswordStrength = PasswordStrength.WEAK,
    /** האם הכפתור "צרי חשבון" פעיל: כל השדות תקינים ותנאי השימוש אושרו. */
    val canSubmit: Boolean = false,
    /** true בזמן שהחשבון נוצר. */
    val loading: Boolean = false,
    /** true אחרי שהחשבון נוצר. המסך עובר אז למסך 02 (אימות מייל). */
    val signedUp: Boolean = false,
    /**
     * קוד שגיאה אם יצירת החשבון נכשלה. EMAIL_IN_USE: הכתובת כבר רשומה,
     * והמסך מציג הודעה שמפנה למסך ההתחברות (רכיב 2).
     */
    val error: ErrorCode? = null,
)

/**
 * ה-ViewModel של מסך 01 · הרשמה (משימה 27).
 * המשתמשת ממלאת שם מלא, כתובת דוא״ל וסיסמה, מאשרת את תנאי השימוש ויוצרת חשבון.
 *
 * ה-Repository מתקבל מבחוץ, כדי שבבדיקות אפשר יהיה לתת לו שירות אימות מדומה.
 * באפליקציה עצמה הוא מגיע מ-ServiceLocator (ערך ברירת המחדל).
 */
class CreateAccountViewModel(
    private val auth: AuthRepository = ServiceLocator.authRepository,
) : ViewModel() {

    /** כותרת המסך. _title אפשר לשנות רק מתוך ה-ViewModel; המסך מקבל את title, שאפשר רק לקרוא. */
    private val _title = MutableLiveData("01 · הרשמה")
    val title: LiveData<String> = _title

    /** כל מצב המסך. המסך "מאזין" ל-state (LiveData) ומצייר את עצמו מחדש בכל שינוי. */
    private val _state = MutableLiveData(CreateAccountState())
    val state: LiveData<CreateAccountState> = _state

    /** המצב הנוכחי של המסך (או מצב התחלתי, אם עוד אין). כל פעולה משנה עותק שלו. */
    private fun current() = _state.value ?: CreateAccountState()

    /** נקרא בכל הקלדה בשדה השם (רכיב 1). הודעת שגיאה קודמת מהשרת נמחקת. */
    fun onNameTyped(text: String) = update(current().copy(name = text, error = null))

    /** נקרא בכל הקלדה בשדה המייל (רכיב 2). הודעת שגיאה קודמת מהשרת נמחקת. */
    fun onEmailTyped(text: String) = update(current().copy(email = text, error = null))

    /** נקרא בכל הקלדה בשדה הסיסמה (רכיב 3). מעדכן גם את מד החוזק. */
    fun onPasswordTyped(text: String) = update(current().copy(password = text, error = null))

    /** סימון או ביטול של "אני מסכימה לתנאי השימוש" (רכיב 4). */
    fun onTermsChecked(checked: Boolean) = update(current().copy(termsAccepted = checked))

    /** "צרי חשבון": יוצרת את החשבון, ו-AuthRepository שולח קישור אימות למייל. */
    fun submit() {
        val s = current()
        if (!s.canSubmit || s.loading) return
        _state.value = s.copy(loading = true, error = null)
        viewModelScope.launch {
            auth.signUp(s.name, s.email, s.password)
                .onSuccess { _state.value = current().copy(loading = false, signedUp = true) }
                .onFailure { e ->
                    val code = (e as? AppException)?.code
                    _state.value = current().copy(loading = false, error = code ?: ErrorCode.NETWORK_ERROR)
                }
        }
    }

    /** המסך קורא לזה אחרי המעבר למסך 02, כדי שחזרה אחורה לא תעביר אותו שוב. */
    fun onNavigated() {
        _state.value = current().copy(signedUp = false)
    }

    /** מחשבת מחדש את השגיאות ואת מצב הכפתור, אחרי כל שינוי. */
    private fun update(s: CreateAccountState) {
        val nameOk = s.name.trim().length in MIN_NAME..MAX_NAME
        val emailOk = AuthRepository.isValidEmail(s.email)
        val passwordOk = s.password.length >= AuthRepository.MIN_PASSWORD_LENGTH
        _state.value = s.copy(
            // שגיאה מוצגת רק אחרי שהוקלד משהו בשדה; שדה ריק רק משבית את הכפתור
            nameError = s.name.isNotEmpty() && !nameOk,
            emailError = s.email.isNotEmpty() && !emailOk,
            passwordError = s.password.isNotEmpty() && !passwordOk,
            passwordStrength = strengthOf(s.password),
            canSubmit = nameOk && emailOk && passwordOk && s.termsAccepted,
        )
    }

    companion object {
        /** שם מלא: 2 עד 40 תווים (מסך 01, רכיב 1). */
        const val MIN_NAME = 2
        const val MAX_NAME = 40

        /**
         * חוזק הסיסמה. סוגי התווים: אותיות (בכל שפה), ספרות וסימנים.
         * - חלשה: פחות מ-8 תווים (אי אפשר ליצור חשבון).
         * - חזקה: 8 תווים לפחות עם שלושת הסוגים, או 12 תווים לפחות עם שני סוגים.
         * - בינונית: כל סיסמה אחרת של 8 תווים לפחות.
         */
        fun strengthOf(password: String): PasswordStrength {
            if (password.length < AuthRepository.MIN_PASSWORD_LENGTH) return PasswordStrength.WEAK
            val kinds = listOf(
                password.any { it.isLetter() },
                password.any { it.isDigit() },
                password.any { !it.isLetterOrDigit() },
            ).count { it }
            val strong = kinds == 3 || (password.length >= STRONG_LENGTH && kinds >= 2)
            return if (strong) PasswordStrength.STRONG else PasswordStrength.MEDIUM
        }

        /** אורך שממנו מספיקים שני סוגי תווים לסיסמה חזקה. */
        const val STRONG_LENGTH = 12
    }
}
