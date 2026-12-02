package com.smartcart.app.viewmodel

import androidx.arch.core.executor.testing.InstantTaskExecutorRule
import com.smartcart.app.data.ErrorCode
import com.smartcart.app.data.auth.AuthRepository
import com.smartcart.app.data.auth.FakeAuthService
import com.smartcart.app.viewmodel.auth.CreateAccountViewModel
import com.smartcart.app.viewmodel.auth.PasswordStrength
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** בדיקות ל-ViewModel של מסך 01 · הרשמה (משימה 27): בדיקת השדות, מצב הכפתור ויצירת החשבון. */
@OptIn(ExperimentalCoroutinesApi::class)
class CreateAccountViewModelTest {

    /** LiveData מתעדכן מיד, בלי ה-Main thread של אנדרואיד. */
    @get:Rule
    val instantLiveData = InstantTaskExecutorRule()

    private val service = FakeAuthService()
    private val auth = AuthRepository(service)

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher()) // viewModelScope רץ מיד בבדיקה

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun state(vm: CreateAccountViewModel) = vm.state.value!!

    /** ViewModel שכל השדות בו מולאו נכון ותנאי השימוש אושרו. */
    private fun filledViewModel(email: String = "yiska@test.com") = CreateAccountViewModel(auth).apply {
        onNameTyped("יסכה נגוסה")
        onEmailTyped(email)
        onPasswordTyped("12345678")
        onTermsChecked(true)
    }

    @Test
    fun anEmptyFormShowsNoErrorsButTheButtonIsDisabled() {
        val vm = CreateAccountViewModel(auth)

        assertFalse(state(vm).nameError)
        assertFalse(state(vm).emailError)
        assertFalse(state(vm).passwordError)
        assertFalse(state(vm).canSubmit)
    }

    @Test
    fun nameMustBe2To40Characters() {
        val vm = CreateAccountViewModel(auth)

        for (bad in listOf("י", " י ", "א".repeat(41))) {
            vm.onNameTyped(bad)
            assertTrue("\"$bad\" should be rejected", state(vm).nameError)
        }
        for (good in listOf("יס", "יסכה נגוסה", "א".repeat(40))) {
            vm.onNameTyped(good)
            assertFalse("\"$good\" should be accepted", state(vm).nameError)
        }
    }

    @Test
    fun emailMustBeAValidAddress() {
        val vm = CreateAccountViewModel(auth)

        for (bad in listOf("yiska", "yiska@", "yiska@test", "yiska test@test.com")) {
            vm.onEmailTyped(bad)
            assertTrue("\"$bad\" should be rejected", state(vm).emailError)
        }
        vm.onEmailTyped("yiska@test.com")
        assertFalse(state(vm).emailError)
    }

    @Test
    fun passwordMustBeAtLeast8Characters() {
        val vm = CreateAccountViewModel(auth)

        vm.onPasswordTyped("1234567")
        assertTrue(state(vm).passwordError)

        vm.onPasswordTyped("12345678")
        assertFalse(state(vm).passwordError)
    }

    @Test
    fun theStrengthMeterFollowsLengthAndKindsOfCharacters() {
        val vm = CreateAccountViewModel(auth)

        val expected = mapOf(
            "abc12" to PasswordStrength.WEAK, // קצרה מ-8
            "abcdefgh" to PasswordStrength.MEDIUM, // רק אותיות
            "abcd1234" to PasswordStrength.MEDIUM, // שני סוגים, פחות מ-12 תווים
            "abc123!@" to PasswordStrength.STRONG, // אותיות, ספרות וסימנים
            "abcdef123456" to PasswordStrength.STRONG, // 12 תווים עם שני סוגים
            "סיסמה1234!" to PasswordStrength.STRONG, // גם אותיות בעברית נחשבות
        )
        for ((password, strength) in expected) {
            vm.onPasswordTyped(password)
            assertEquals("\"$password\"", strength, state(vm).passwordStrength)
        }

        // המד רק מציג: סיסמה בינונית מספיקה ליצירת חשבון
        vm.onNameTyped("יסכה נגוסה")
        vm.onEmailTyped("yiska@test.com")
        vm.onTermsChecked(true)
        vm.onPasswordTyped("abcdefgh")
        assertTrue(state(vm).canSubmit)
    }

    @Test
    fun theButtonIsEnabledOnlyWhenEverythingIsValidAndTheTermsAreAccepted() {
        val vm = filledViewModel()
        assertTrue(state(vm).canSubmit)

        vm.onTermsChecked(false)
        assertFalse("terms are required", state(vm).canSubmit)

        vm.onTermsChecked(true)
        vm.onPasswordTyped("123")
        assertFalse("a short password disables the button", state(vm).canSubmit)
    }

    @Test
    fun submittingCreatesTheAccountAndSendsAVerificationEmail() {
        val vm = filledViewModel()

        vm.submit()

        assertTrue(state(vm).signedUp)
        assertFalse(state(vm).loading)
        assertNull(state(vm).error)
        val user = auth.currentUser()
        assertNotNull(user)
        assertEquals("יסכה נגוסה", user!!.displayName)
        assertFalse(user.isEmailVerified) // המשתמשת עוברת למסך 02 כדי לאמת את הכתובת
        assertEquals(1, service.verificationEmailsSent)
    }

    @Test
    fun anEmailThatIsAlreadyRegisteredShowsAnError() {
        filledViewModel("taken@test.com").submit()
        auth.signOut()

        val vm = filledViewModel("taken@test.com")
        vm.submit()

        assertEquals(ErrorCode.EMAIL_IN_USE, state(vm).error)
        assertFalse(state(vm).signedUp)
        assertFalse(state(vm).loading)
    }

    @Test
    fun submittingWithoutAcceptingTheTermsDoesNothing() {
        val vm = filledViewModel()
        vm.onTermsChecked(false)

        vm.submit()

        assertFalse(state(vm).signedUp)
        assertNull(auth.currentUser())
    }
}
