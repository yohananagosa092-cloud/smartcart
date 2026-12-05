package com.smartcart.app.viewmodel

import androidx.arch.core.executor.testing.InstantTaskExecutorRule
import com.smartcart.app.data.ErrorCode
import com.smartcart.app.data.auth.AuthRepository
import com.smartcart.app.data.auth.FakeAuthService
import com.smartcart.app.data.repository.UserRepository
import com.smartcart.app.data.source.FakeDataSource
import com.smartcart.app.viewmodel.auth.SignInDestination
import com.smartcart.app.viewmodel.auth.SignInViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** בדיקות ל-ViewModel של מסך 04 · התחברות (אינטגרציה 1): השדות, לאן עוברים ויצירת הפרופיל. */
@OptIn(ExperimentalCoroutinesApi::class)
class SignInViewModelTest {

    /** LiveData מתעדכן מיד, בלי ה-Main thread של אנדרואיד. */
    @get:Rule
    val instantLiveData = InstantTaskExecutorRule()

    /** שירות אימות מדומה ומקור נתונים מדומה, ושכבות האימות והפרופיל שעובדות מולם. */
    private val service = FakeAuthService()
    private val auth = AuthRepository(service)
    private val source = FakeDataSource(delayMs = 0, seed = false)
    private val users = UserRepository(source)

    /** לפני כל בדיקה: viewModelScope רץ מיד, ויש חשבון קיים שהתנתק (כמו בפתיחה מחדש של האפליקציה). */
    @Before
    fun setUp() = runBlocking {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val user = auth.signUp("דנה", "dana@test.com", "12345678").getOrThrow()
        source.signedInUid = user.uid // אותה משתמשת גם במקור הנתונים
        auth.signOut()
    }

    /** אחרי כל בדיקה: מחזירים את ה-Dispatcher הרגיל. */
    @After
    fun tearDown() = Dispatchers.resetMain()

    /** המצב הנוכחי של המסך. */
    private fun state(vm: SignInViewModel) = vm.state.value!!

    /** ViewModel שהוקלדו בו מייל וסיסמה. */
    private fun typed(email: String = "dana@test.com", password: String = "12345678") =
        SignInViewModel(auth, users).apply {
            onEmailTyped(email)
            onPasswordTyped(password)
        }

    /** כתובת לא תקינה מציגה שגיאה ומשביתה את הכפתור; טופס ריק רק משבית. */
    @Test
    fun theButtonNeedsAValidEmailAndAPassword() {
        val vm = SignInViewModel(auth, users)
        assertFalse(state(vm).emailError)
        assertFalse(state(vm).canSubmit)

        vm.onEmailTyped("dana@")
        assertTrue(state(vm).emailError)

        vm.onEmailTyped("dana@test.com")
        assertFalse(state(vm).canSubmit) // עוד אין סיסמה
        vm.onPasswordTyped("x")
        assertTrue(state(vm).canSubmit)
    }

    /** כתובת שלא אומתה: עוברים למסך 02, ולא נוצר פרופיל. */
    @Test
    fun anUnverifiedEmailGoesToVerify() = runBlocking {
        val vm = typed()
        vm.submit()
        assertEquals(SignInDestination.VERIFY_EMAIL, state(vm).destination)
        assertNull(users.currentUser().getOrThrow())
    }

    /** כתובת מאומתת: נוצר פרופיל (אם חסר) ועוברים לבית. */
    @Test
    fun aVerifiedEmailCreatesTheProfileAndGoesHome() = runBlocking {
        service.verifyEmail("dana@test.com")
        val vm = typed()
        vm.submit()
        assertEquals(SignInDestination.HOME, state(vm).destination)
        assertEquals("דנה", users.currentUser().getOrThrow()!!.displayName)
    }

    /** סיסמה שגויה: הודעה כללית (WRONG_CREDENTIALS), בלי מעבר. */
    @Test
    fun aWrongPasswordShowsAGeneralError() {
        val vm = typed(password = "wrong-password")
        vm.submit()
        assertEquals(ErrorCode.WRONG_CREDENTIALS, state(vm).error)
        assertNull(state(vm).destination)
        assertFalse(state(vm).loading)
    }

    /** התחברות שמורה של משתמשת מאומתת (FR-5): המסך עובר מיד לבית. */
    @Test
    fun aSavedSignInGoesStraightHome() = runBlocking {
        service.verifyEmail("dana@test.com")
        auth.signIn("dana@test.com", "12345678").getOrThrow()
        assertEquals(SignInDestination.HOME, state(SignInViewModel(auth, users)).destination)
    }
}
