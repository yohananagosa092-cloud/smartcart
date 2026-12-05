package com.smartcart.app.viewmodel

import androidx.arch.core.executor.testing.InstantTaskExecutorRule
import com.smartcart.app.data.ErrorCode
import com.smartcart.app.data.auth.AuthRepository
import com.smartcart.app.data.auth.FakeAuthService
import com.smartcart.app.data.repository.UserRepository
import com.smartcart.app.data.source.FakeDataSource
import com.smartcart.app.viewmodel.auth.VerifyEmailViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** בדיקות ל-ViewModel של מסך 02 · אימות מייל (אינטגרציה 1): בדיקת האימות, יצירת הפרופיל והשליחה החוזרת. */
@OptIn(ExperimentalCoroutinesApi::class)
class VerifyEmailViewModelTest {

    /** LiveData מתעדכן מיד, בלי ה-Main thread של אנדרואיד. */
    @get:Rule
    val instantLiveData = InstantTaskExecutorRule()

    /** שירות אימות מדומה ומקור נתונים מדומה, ושכבות האימות והפרופיל שעובדות מולם. */
    private val service = FakeAuthService()
    private val auth = AuthRepository(service)
    private val source = FakeDataSource(delayMs = 0, seed = false)
    private val users = UserRepository(source)

    /** שעון מדומה: הבדיקה מקדמת אותו בעצמה, בלי לחכות באמת 60 שניות. */
    private var now = 1_000_000L

    /** לפני כל בדיקה: viewModelScope רץ מיד, ונרשמת משתמשת חדשה (כמו אחרי מסך 01). */
    @Before
    fun setUp() = runBlocking {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val user = auth.signUp("יסכה נגוסה", "yiska@test.com", "12345678").getOrThrow()
        source.signedInUid = user.uid // אותה משתמשת מחוברת גם במקור הנתונים
    }

    /** אחרי כל בדיקה: מחזירים את ה-Dispatcher הרגיל. */
    @After
    fun tearDown() = Dispatchers.resetMain()

    /** יוצרת ViewModel עם השעון המדומה. */
    private fun viewModel() = VerifyEmailViewModel(auth, users) { now }

    /** המצב הנוכחי של המסך. */
    private fun state(vm: VerifyEmailViewModel) = vm.state.value!!

    /** הכתובת מוצגת באופן חלקי (רכיב 1). */
    @Test
    fun theEmailIsShownPartially() {
        assertEquals("y•••@test.com", state(viewModel()).maskedEmail)
        assertEquals("", VerifyEmailViewModel.maskEmail("not-an-email"))
    }

    /** "אימתתי, המשך" לפני הלחיצה על הקישור: הודעה, ואין מעבר ואין פרופיל. */
    @Test
    fun continueBeforeVerifyingShowsAMessage() = runBlocking {
        val vm = viewModel()
        vm.onContinue()
        assertTrue(state(vm).notVerifiedYet)
        assertFalse(state(vm).verified)
        assertEquals(null, users.currentUser().getOrThrow())
    }

    /** אחרי הלחיצה על הקישור: נוצר פרופיל ב-users והמסך עובר לבית (תהליך 6.1 שלב 4). */
    @Test
    fun continueAfterVerifyingCreatesTheProfile() = runBlocking {
        service.verifyEmail("yiska@test.com")
        val vm = viewModel()
        vm.onContinue()
        assertTrue(state(vm).verified)
        val profile = users.currentUser().getOrThrow()
        assertNotNull(profile)
        assertEquals("יסכה נגוסה", profile!!.displayName)
        assertEquals("yiska@test.com", profile.email)
    }

    /** "מייל שגוי?" (רכיב 4): החשבון עם הכתובת השגויה נמחק, והמסך חוזר להרשמה. */
    @Test
    fun wrongEmailDeletesTheUnverifiedAccount() = runBlocking {
        val vm = viewModel()
        vm.onWrongEmail()
        assertTrue(state(vm).backToSignUp)
        assertFalse(service.hasAccount("yiska@test.com"))
        // הכתובת פנויה שוב: אפשר להירשם איתה מחדש
        assertTrue(auth.signUp("יסכה נגוסה", "yiska@test.com", "12345678").isSuccess)
    }

    /** חשבון שכבר אומת לא נמחק דרך "מייל שגוי?" (מוחקים חשבון מאומת רק במסך 18). */
    @Test
    fun aVerifiedAccountIsNotDeleted() {
        service.verifyEmail("yiska@test.com")
        val vm = viewModel()
        vm.onWrongEmail()
        assertEquals(ErrorCode.ALREADY_VERIFIED, state(vm).error)
        assertFalse(state(vm).backToSignUp)
        assertTrue(service.hasAccount("yiska@test.com"))
    }

    /** השליחה החוזרת זמינה רק 60 שניות אחרי השליחה הקודמת (רכיב 3). */
    @Test
    fun resendIsAvailableOnlyAfter60Seconds() {
        val vm = viewModel()
        val sentAtSignUp = service.verificationEmailsSent

        vm.onResend() // מיד: עוד לא
        assertEquals(sentAtSignUp, service.verificationEmailsSent)
        assertEquals(60, vm.secondsUntilResend())

        now += 59_500
        assertEquals(1, vm.secondsUntilResend())

        now += 500 // עברו 60 שניות
        vm.onResend()
        assertEquals(sentAtSignUp + 1, service.verificationEmailsSent)
        // והספירה מתחילה מחדש
        assertEquals(60, vm.secondsUntilResend())
    }
}
