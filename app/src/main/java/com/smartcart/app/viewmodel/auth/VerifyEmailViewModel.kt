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

/** כל מה שמסך 02 צריך כדי להציג את עצמו, באובייקט אחד. */
data class VerifyEmailState(
    /** הכתובת שאליה נשלח הקישור, מוצגת באופן חלקי, למשל "y•••@gmail.com" (רכיב 1). */
    val maskedEmail: String = "",
    /** true בזמן הבדיקה מול Firebase או בזמן השליחה החוזרת. */
    val loading: Boolean = false,
    /** true אחרי "אימתתי, המשך" כשהכתובת עוד לא אומתה; המסך מציג הודעה (רכיב 2). */
    val notVerifiedYet: Boolean = false,
    /** מתי (במילישניות) אפשר לשלוח שוב את הקישור; המסך מציג ספירה לאחור (רכיב 3). */
    val resendAvailableAt: Long = 0L,
    /** true אחרי שהכתובת אומתה והפרופיל קיים. המסך עובר אז למסך 06 (בית). */
    val verified: Boolean = false,
    /** true אחרי שהחשבון עם הכתובת השגויה נמחק. המסך חוזר אז למסך 01 (הרשמה). */
    val backToSignUp: Boolean = false,
    /** קוד שגיאה אם הבדיקה או השליחה נכשלו (למשל אין אינטרנט). */
    val error: ErrorCode? = null,
)

/**
 * ה-ViewModel של מסך 02 · אימות מייל (אינטגרציה 1, תהליך 6.1 שלבים 3–4).
 * המשתמשת לוחצת על הקישור במייל, חוזרת ולוחצת "אימתתי, המשך". אם הכתובת אומתה,
 * נוצר הפרופיל שלה ב-users (רק אם עוד אין) והיא עוברת למסך הבית.
 *
 * ה-Repositories והשעון מתקבלים מבחוץ, כדי שבבדיקות אפשר יהיה לתת נתוני דמה ושעון מדומה.
 */
class VerifyEmailViewModel(
    private val auth: AuthRepository = ServiceLocator.authRepository,
    private val users: UserRepository = ServiceLocator.userRepository,
    private val clock: () -> Long = System::currentTimeMillis,
) : ViewModel() {

    /** כותרת המסך. */
    private val _title = MutableLiveData("02 · אימות מייל")
    val title: LiveData<String> = _title

    /**
     * מצב המסך. המסך נפתח מיד אחרי ההרשמה, שבה כבר נשלח קישור,
     * ולכן השליחה החוזרת זמינה רק 60 שניות אחרי פתיחת המסך.
     */
    private val _state = MutableLiveData(
        VerifyEmailState(
            maskedEmail = maskEmail(auth.currentUser()?.email.orEmpty()),
            resendAvailableAt = clock() + RESEND_DELAY_MS,
        ),
    )
    val state: LiveData<VerifyEmailState> = _state

    /** המצב הנוכחי של המסך. */
    private fun current() = _state.value ?: VerifyEmailState()

    /**
     * "אימתתי, המשך" (רכיב 2): מרעננת את פרטי המשתמשת מ-Firebase ובודקת אם הכתובת אומתה.
     * אם כן, יוצרת את הפרופיל אם הוא חסר ועוברת למסך הבית; אם לא, מציגה הודעה.
     */
    fun onContinue() {
        if (current().loading) return
        _state.value = current().copy(loading = true, notVerifiedYet = false, error = null)
        viewModelScope.launch {
            val verified = auth.checkEmailVerified().getOrElse { return@launch fail(it) }
            if (!verified) {
                _state.value = current().copy(loading = false, notVerifiedYet = true)
                return@launch
            }
            val user = auth.currentUser() ?: return@launch fail(AppException(ErrorCode.NOT_SIGNED_IN))
            users.ensureProfile(user.displayName, user.email)
                .onSuccess { _state.value = current().copy(loading = false, verified = true) }
                .onFailure { fail(it) }
        }
    }

    /** "שליחה חוזרת" (רכיב 3): זמינה רק 60 שניות אחרי השליחה הקודמת. */
    fun onResend() {
        val s = current()
        if (s.loading || clock() < s.resendAvailableAt) return
        _state.value = s.copy(loading = true, error = null)
        viewModelScope.launch {
            auth.resendVerification()
                .onSuccess {
                    _state.value = current().copy(loading = false, resendAvailableAt = clock() + RESEND_DELAY_MS)
                }
                .onFailure { fail(it) }
        }
    }

    /**
     * "מייל שגוי? שני אותו" (רכיב 4): מוחקת את החשבון שעוד לא אומת וחוזרת להרשמה,
     * שם המשתמשת מקלידה את הכתובת הנכונה.
     */
    fun onWrongEmail() {
        if (current().loading) return
        _state.value = current().copy(loading = true, error = null)
        viewModelScope.launch {
            auth.deleteUnverifiedAccount()
                .onSuccess { _state.value = current().copy(loading = false, backToSignUp = true) }
                .onFailure { fail(it) }
        }
    }

    /** כמה שניות נשארו עד שאפשר לשלוח שוב (0 = אפשר עכשיו). המסך קורא לזה כל שנייה לספירה לאחור. */
    fun secondsUntilResend(): Int {
        val left = current().resendAvailableAt - clock()
        return if (left <= 0) 0 else ((left + 999) / 1000).toInt()
    }

    /** המסך קורא לזה אחרי המעבר (לבית או להרשמה), כדי שחזרה אחורה לא תעביר אותו שוב. */
    fun onNavigated() {
        _state.value = current().copy(verified = false, backToSignUp = false)
    }

    /** מציגה שגיאה ומפסיקה את מצב הטעינה. */
    private fun fail(e: Throwable) {
        val code = (e as? AppException)?.code ?: ErrorCode.NETWORK_ERROR
        _state.value = current().copy(loading = false, error = code)
    }

    companion object {
        /** שליחה חוזרת זמינה 60 שניות אחרי השליחה הקודמת (מסך 02, רכיב 3). */
        const val RESEND_DELAY_MS = 60_000L

        /**
         * כתובת מוסתרת חלקית: האות הראשונה של החלק שלפני ה-@, ואחריה נקודות.
         * לדוגמה "yiska@gmail.com" ← "y•••@gmail.com". כתובת בלי @ מוחזרת ריקה.
         */
        fun maskEmail(email: String): String {
            val at = email.indexOf('@')
            if (at < 1) return ""
            return email.first() + "•••" + email.substring(at)
        }
    }
}
