package com.smartcart.app

import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.NoMatchingViewException
import androidx.test.espresso.action.ViewActions.clearText
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.closeSoftKeyboard
import androidx.test.espresso.action.ViewActions.replaceText
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.hasDescendant
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.smartcart.app.data.ServiceLocator
import com.smartcart.app.data.auth.FakeAuthService
import com.smartcart.app.data.source.FakeDataSource
import kotlinx.coroutines.runBlocking
import org.hamcrest.Description
import org.hamcrest.Matcher
import org.hamcrest.Matchers.containsString
import org.hamcrest.TypeSafeMatcher
import org.junit.After
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith

/**
 * משימה 62: בדיקות ממשק (Espresso) על המסכים האמיתיים של האפליקציה.
 * Espresso "לוחץ" ו"מקליד" כמו משתמשת, ובודק מה מוצג על המסך.
 *
 * שלוש בדיקות: התחברות עם סיסמה שגויה, התחברות נכונה, ויצירת רשימה עם הוספת פריט מהקטלוג.
 * הבדיקות רצות מול נתוני דמה (FakeDataSource ו-FakeAuthService), ולא מול Firebase,
 * כדי שירוצו מהר, בלי אינטרנט ובלי ליצור חשבונות אמיתיים.
 *
 * מריצים: ./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.smartcart.app.EspressoUiTest
 */
@RunWith(AndroidJUnit4::class)
class EspressoUiTest {

    companion object {
        /**
         * לפני כל הבדיקות: מחליפים את Firebase בנתוני דמה, עוד לפני שמסך כלשהו נפתח.
         * עם הרשימה לדוגמה (seed), כמו ב-DemoListFlowTest: כל בדיקות המכשיר משתמשות באותם נתוני דמה,
         * והבדיקה ההיא צריכה את הרשימה לדוגמה. הבדיקות כאן עובדות עם משתמשת חדשה, ולא נוגעות בה.
         */
        @JvmStatic
        @BeforeClass
        fun useFakeData() {
            ServiceLocator.installTestSource(FakeDataSource(delayMs = 0), FakeAuthService())
        }

        /** הסיסמה של חשבון הבדיקה (בנתוני הדמה בלבד). */
        const val PASSWORD = "Test-12345"
    }

    /** נתוני הדמה ושירות האימות המדומה שהאפליקציה משתמשת בהם בבדיקה. */
    private val source get() = ServiceLocator.testSource as FakeDataSource
    private val auth get() = ServiceLocator.testAuth as FakeAuthService

    /** כתובת חדשה לכל בדיקה, כדי שבדיקה אחת לא תשפיע על אחרת. */
    private val email = "espresso-${System.nanoTime()}@test.com"

    /** המשתמשת שהייתה מחוברת בנתוני הדמה לפני הבדיקה, כדי להחזיר אותה בסוף. */
    private var previousUid: String? = null

    /** לפני כל בדיקה: יוצרים חשבון עם מייל מאומת, ומנתקים אותו, כדי שהאפליקציה תיפתח במסך ההתחברות. */
    @Before
    fun createVerifiedAccount() = runBlocking {
        previousUid = source.signedInUid
        val user = auth.signUp("יסכה בדיקה", email, PASSWORD)
        auth.verifyEmail(email)
        auth.signOut()
        source.signedInUid = user.uid // נתוני הדמה "מכירים" את אותה משתמשת
    }

    /** אחרי כל בדיקה: מנתקים, ומחזירים את המשתמשת הקודמת של נתוני הדמה (לבדיקות האחרות). */
    @After
    fun signOut() {
        auth.signOut()
        source.signedInUid = previousUid
    }

    /** סיסמה שגויה: נשארים במסך ההתחברות ומוצגת הודעה כללית, בלי לפרט אם המייל או הסיסמה שגויים. */
    @Test
    fun wrongPasswordShowsAnErrorAndStaysOnSignIn() {
        ActivityScenario.launch(MainActivity::class.java).use {
            signIn(email, "Wrong-999")

            waitFor(withId(R.id.auth_sign_in_error_text), isDisplayed())
            onView(withId(R.id.auth_sign_in_error_text)).check(matches(withText(R.string.auth_wrong_credentials)))
            onView(withId(R.id.auth_forgot)).check(matches(isDisplayed()))
        }
    }

    /** התחברות נכונה עם מייל מאומת: עוברים למסך הבית. */
    @Test
    fun signInOpensTheHomeScreen() {
        ActivityScenario.launch(MainActivity::class.java).use {
            signIn(email, PASSWORD)

            waitFor(withId(R.id.btn_to_new_list), isDisplayed())
            onView(withId(R.id.home_greeting)).check(matches(withText(containsString("יסכה"))))
        }
    }

    /** הזרימה המלאה: התחברות ← רשימה חדשה ← חיפוש "חלב" בקטלוג ← הוספה ← הפריט מופיע ברשימה. */
    @Test
    fun createAListAndAddAnItemFromTheCatalog() {
        ActivityScenario.launch(MainActivity::class.java).use {
            signIn(email, PASSWORD)
            waitFor(withId(R.id.btn_to_new_list), isDisplayed())

            // רשימה חדשה
            onView(withId(R.id.btn_to_new_list)).perform(click())
            waitFor(withId(R.id.new_list_name), isDisplayed())
            onView(withId(R.id.new_list_name)).perform(replaceText("קניות לשבת"), closeSoftKeyboard())
            onView(withId(R.id.new_list_create)).perform(click())

            // מסך הרשימה נפתח עם השם החדש, ועדיין אין בו פריטים
            waitFor(withId(R.id.list_title), withText("קניות לשבת"))
            onView(withId(R.id.editor_items)).check(matches(childCount(0)))

            // הוספת פריט מהקטלוג
            onView(withId(R.id.editor_add)).perform(scrollTo(), click())
            waitFor(withId(R.id.product_query), isDisplayed())
            onView(withId(R.id.product_query)).perform(replaceText("חלב"), closeSoftKeyboard())
            waitFor(firstResultAddButton(), isDisplayed())
            onView(firstResultAddButton()).perform(click())
            onView(withId(R.id.product_done)).perform(scrollTo(), click())

            // הפריט מופיע ברשימה
            waitFor(withId(R.id.editor_items), childCount(1))
            onView(withId(R.id.editor_items)).check(matches(hasDescendant(withText(containsString("חלב")))))
        }
    }

    /** ממלאת מייל וסיסמה במסך ההתחברות ולוחצת "התחברי". */
    private fun signIn(email: String, password: String) {
        waitFor(withId(R.id.auth_email_value), isDisplayed())
        onView(withId(R.id.auth_email_value)).perform(clearText(), replaceText(email))
        onView(withId(R.id.auth_password_value)).perform(clearText(), replaceText(password), closeSoftKeyboard())
        onView(withId(R.id.auth_submit)).perform(click())
    }

    /**
     * מחכה (עד 10 שניות) שהתצוגה תעמוד בתנאי. Espresso מחכה לבד רק לממשק,
     * לא לעבודה ברקע (coroutines), ולכן אחרי פעולה שטוענת נתונים מחכים כאן.
     */
    private fun waitFor(view: Matcher<View>, condition: Matcher<in View>) {
        val deadline = SystemClock.elapsedRealtime() + 10_000
        while (true) {
            try {
                onView(view).check(matches(condition))
                return
            } catch (e: Throwable) {
                if (e !is AssertionError && e !is NoMatchingViewException) throw e
                if (SystemClock.elapsedRealtime() > deadline) throw e
                SystemClock.sleep(200)
            }
        }
    }

    /** מתאים ל-ViewGroup שיש בו בדיוק [count] ילדים, למשל מספר השורות ברשימה. */
    private fun childCount(count: Int): Matcher<View> = object : TypeSafeMatcher<View>() {
        override fun describeTo(description: Description) {
            description.appendText("has $count children")
        }

        override fun matchesSafely(view: View) = view is ViewGroup && view.childCount == count
    }

    /**
     * כפתור ה-+ בשורה הראשונה של תוצאות החיפוש. יש + בכל שורה, ו-Espresso צריך תצוגה אחת בדיוק,
     * ולכן בוחרים את זו שנמצאת בתוך השורה הראשונה (הילד הראשון של product_results).
     */
    private fun firstResultAddButton(): Matcher<View> = object : TypeSafeMatcher<View>() {
        override fun describeTo(description: Description) {
            description.appendText("the + button of the first search result")
        }

        override fun matchesSafely(view: View): Boolean {
            if (view.id != R.id.list_row_add) return false
            var child: View = view
            var parent = view.parent
            while (parent is ViewGroup) {
                if (parent.id == R.id.product_results) return parent.indexOfChild(child) == 0
                child = parent
                parent = parent.parent
            }
            return false
        }
    }
}
