package com.smartcart.app.viewmodel.auth

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.smartcart.app.data.AppException
import com.smartcart.app.data.ErrorCode
import com.smartcart.app.data.ServiceLocator
import com.smartcart.app.data.auth.AuthRepository
import com.smartcart.app.data.repository.UserRepository
import kotlinx.coroutines.launch

/** לאן המסך עובר אחרי התחברות. */
enum class SignInDestination {
    /** מסך 06 · בית: הכתובת אומתה והפרופיל קיים. */
    HOME,

    /** מסך 02 · אימות מייל: הכתובת עוד לא אומתה. */
    VERIFY_EMAIL,
}

/** כל מה שמסך 04 צריך כדי להציג את עצמו, באובייקט אחד. */
data class SignInState(
    /** מה שהוקלד בשדה המייל (רכיב 1). */
    val email: String = "",
    /** מה שהוקלד בשדה הסיסמה (רכיב 2). */
    val password: String = "",
    /** true כשהכתובת שהוקלדה אינה כתובת דוא״ל תקינה; המבנה נבדק לפני השליחה (רכיב 1). */
    val emailError: Boolean = false,
    /** האם הכפתור "התחברי" פעיל: כתובת תקינה וסיסמה לא ריקה. */
    val canSubmit: Boolean = false,
    /** true בזמן ההתחברות. */
    val loading: Boolean = false,
    /** לאן לעבור אחרי התחברות מוצלחת, או null אם עוד לא. */
    val destination: SignInDestination? = null,
    /**
     * קוד שגיאה אם ההתחברות נכשלה. WRONG_CREDENTIALS: הודעה כללית, בלי לפרט אם המייל או הסיסמה שגויים.
     * TOO_MANY_ATTEMPTS: Firebase חסם זמנית אחרי ניסיונות כושלים רבים (רכיב 4).
     */
    val error: ErrorCode? = null,
)

/**
 * ה-ViewModel של מסך 04 · התחברות (אינטגרציה 1, תהליך 6.3).
 * משתמשת מאומתת עוברת למסך הבית, ולפני כן מוודאים שיש לה פרופיל ב-users
 * (למשל אם אימתה את הכתובת ונכנסה רק עכשיו). משתמשת שלא אימתה עוברת למסך 02.
 *
 * ה-Repositories מתקבלים מבחוץ, כדי שבבדיקות אפשר יהיה לתת להם נתוני דמה.
 */
class SignInViewModel(
    private val auth: AuthRepository = ServiceLocator.authRepository,
    private val users: UserRepository = ServiceLocator.userRepository,
) : ViewModel() {

    /** כותרת המסך. */
    private val _title = MutableLiveData("04 · התחברות")
    val title: LiveData<String> = _title

    /**
     * מצב המסך. אם יש התחברות שמורה במכשיר של משתמשת מאומתת (FR-5),
     * המסך עובר מיד למסך הבית, בלי להקליד שוב.
     */
    private val _state = MutableLiveData(
        SignInState(destination = if (auth.currentUser()?.isEmailVerified == true) SignInDestination.HOME else null),
    )
    val state: LiveData<SignInState> = _state

    /** המצב הנוכחי של המסך. */
    private fun current() = _state.value ?: SignInState()

    /** נקרא בכל הקלדה בשדה המייל. הודעת שגיאה קודמת מהשרת נמחקת. */
    fun onEmailTyped(text: String) = update(current().copy(email = text, error = null))

    /** נקרא בכל הקלדה בשדה הסיסמה. הודעת שגיאה קודמת מהשרת נמחקת. */
    fun onPasswordTyped(text: String) = update(current().copy(password = text, error = null))

    /**
     * "התחברי" (רכיב 4). אם הכתובת אומתה: יוצרת פרופיל אם חסר ועוברת לבית.
     * אם לא אומתה: עוברת למסך 02.
     */
    fun submit() {
        val s = current()
        if (!s.canSubmit || s.loading) return
        _state.value = s.copy(loading = true, error = null)
        viewModelScope.launch {
            val user = auth.signIn(s.email, s.password).getOrElse { return@launch fail(it) }
            if (!user.isEmailVerified) {
                _state.value = current().copy(loading = false, destination = SignInDestination.VERIFY_EMAIL)
                return@launch
            }
            users.ensureProfile(user.displayName, user.email)
                .onSuccess { _state.value = current().copy(loading = false, destination = SignInDestination.HOME) }
                .onFailure { fail(it) }
        }
    }

    /** המסך קורא לזה אחרי המעבר, כדי שחזרה אחורה לא תעביר אותו שוב. */
    fun onNavigated() {
        _state.value = current().copy(destination = null)
    }

    /** מחשבת מחדש את השגיאה ואת מצב הכפתור אחרי כל הקלדה. */
    private fun update(s: SignInState) {
        val emailOk = AuthRepository.isValidEmail(s.email)
        _state.value = s.copy(
            // שגיאה מוצגת רק אחרי שהוקלד משהו; שדה ריק רק משבית את הכפתור
            emailError = s.email.isNotEmpty() && !emailOk,
            canSubmit = emailOk && s.password.isNotEmpty(),
        )
    }

    /** מציגה שגיאה ומפסיקה את מצב הטעינה. */
    private fun fail(e: Throwable) {
        val code = (e as? AppException)?.code ?: ErrorCode.NETWORK_ERROR
        _state.value = current().copy(loading = false, error = code)
    }
}
