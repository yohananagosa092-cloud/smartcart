package com.smartcart.app

import android.graphics.Bitmap
import android.os.SystemClock
import android.view.View
import android.view.MotionEvent
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.view.accessibility.AccessibilityNodeInfo
import androidx.navigation.fragment.NavHostFragment
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.material.tabs.TabLayout
import com.google.android.material.textfield.TextInputLayout
import com.smartcart.app.ui.components.QuantitySelectorView
import java.io.File
import org.junit.Assert.assertTrue
import com.smartcart.app.data.ServiceLocator
import com.smartcart.app.data.auth.FakeAuthService
import org.junit.BeforeClass
import com.smartcart.app.data.source.FakeDataSource
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DemoListFlowTest {
    companion object {
        @JvmStatic
        @BeforeClass
        fun isolateSessionBeforeAnyActivityLaunches() {
            ServiceLocator.installTestSource(FakeDataSource(delayMs = 50), FakeAuthService())
        }
    }

    @Test
    fun rendersAuthScreensAndValidatesAnInvalidEmailLocally() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.await { findViewById<View>(R.id.auth_forgot) != null }
            capture("01-sign-in")
            scenario.setText(R.id.auth_email_value, "invalid")
            scenario.setText(R.id.auth_password_value, "example1!")
            scenario.click(R.id.auth_submit)
            scenario.await { findViewById<TextInputLayout>(R.id.auth_email_field)?.error != null }
            capture("01-invalid-email")
            scenario.click(R.id.auth_alternate)
            scenario.await { findViewById<View>(R.id.auth_terms_check) != null }
            capture("02-registration")
            scenario.click(R.id.auth_submit)
            scenario.await { findViewById<View>(R.id.auth_terms_validation)?.visibility == View.VISIBLE }
            capture("02-missing-terms")
            scenario.onActivity { it.findViewById<android.widget.CompoundButton>(R.id.auth_terms_check).isChecked = true }
            scenario.setText(R.id.auth_name_value, "א")
            scenario.setText(R.id.auth_email_value, "example@example.invalid")
            scenario.setText(R.id.auth_password_value, "1234")
            scenario.click(R.id.auth_submit)
            scenario.await { findViewById<TextInputLayout>(R.id.auth_name_field)?.error != null }
            capture("02-invalid-name")
            scenario.click(R.id.auth_header_back)
            scenario.await { findViewById<View>(R.id.auth_forgot) != null }
            scenario.onActivity {
                val host = it.supportFragmentManager.findFragmentById(R.id.nav_host_fragment) as NavHostFragment
                host.navController.navigate(R.id.verifyEmailFragment)
            }
            scenario.await { findViewById<View>(R.id.auth_resend) != null }
            capture("03-verify")
            scenario.click(R.id.auth_header_back)
            scenario.await { findViewById<View>(R.id.auth_forgot) != null }
            scenario.click(R.id.auth_forgot)
            scenario.await { findViewById<View>(R.id.auth_reset_heading) != null }
            capture("04-reset")
            scenario.setText(R.id.auth_email_value, "invalid")
            scenario.click(R.id.auth_submit)
            scenario.await { findViewById<TextInputLayout>(R.id.auth_email_field)?.error != null }
        }
    }

    @Test
    fun createsListAndAddsCatalogAndFreeItems() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val host = activity.supportFragmentManager.findFragmentById(R.id.nav_host_fragment) as NavHostFragment
                if (host.navController.currentDestination?.id != R.id.homeFragment) {
                    host.navController.navigate(R.id.homeFragment)
                }
            }
            scenario.await { findViewById<TextView>(R.id.home_created)?.text?.isNotBlank() == true }
            scenario.click(R.id.home_counts)
            scenario.await { (findViewById<LinearLayout>(R.id.owned_rows)?.childCount ?: 0) > 0 }
            scenario.click(R.id.flow_back)
            scenario.await { findViewById<View>(R.id.btn_to_new_list) != null }
            scenario.click(R.id.btn_to_new_list)
            scenario.await { findViewById<View>(R.id.new_list_create) != null }
            capture("06-new-list")
            scenario.click(R.id.new_list_create)
            scenario.click(R.id.new_weekend)
            scenario.click(R.id.new_list_create)
            scenario.await { findViewById<View>(R.id.editor_add)?.isEnabled == true }
            capture("08-empty-editor")
            scenario.click(R.id.editor_add)
            scenario.await { findViewById<EditText>(R.id.product_query) != null }
            scenario.onActivity { assertTrue(it.findViewById<TabLayout>(R.id.product_tabs).tabCount == 2) }
            scenario.setText(R.id.product_query, "ח")
            scenario.onActivity { assertTrue(it.findViewById<LinearLayout>(R.id.product_results).childCount == 0) }
            scenario.onActivity { it.findViewById<EditText>(R.id.product_query).setText("חלב") }
            scenario.await { findViewById<View>(R.id.list_row_add) != null }
            scenario.await { findViewById<View>(R.id.product_free_shortcut)?.visibility == View.VISIBLE }
            capture("07-catalog-search")
            scenario.click(R.id.list_row_add)
            scenario.await {
                findViewById<TextView>(com.google.android.material.R.id.snackbar_text)?.text ==
                    getString(R.string.list_write_ok)
            }
            scenario.click(R.id.list_row_add)
            scenario.setText(R.id.product_query, "פטרוזיליה")
            scenario.await { findViewById<View>(R.id.product_fallback)?.visibility == View.VISIBLE }
            capture("07-no-results")
            scenario.click(R.id.product_fallback)
            scenario.await { findViewById<EditText>(R.id.product_free_name)?.text?.toString() == "פטרוזיליה" }
            scenario.await { findViewById<View>(R.id.product_free_add)?.isEnabled == true }
            scenario.setText(R.id.product_free_quantity, "0")
            scenario.click(R.id.product_free_add)
            scenario.await { findViewById<EditText>(R.id.product_free_quantity)?.error != null }
            scenario.setText(R.id.product_free_quantity, "4")
            scenario.setText(R.id.product_free_note, "טרייה")
            capture("07-free-item")
            scenario.click(R.id.product_free_add)
            scenario.await { findViewById<EditText>(R.id.product_free_name)?.text?.isEmpty() == true }
            scenario.click(R.id.product_done)
            scenario.await {
                findViewById<LinearLayout>(R.id.editor_items)?.childCount == 2 &&
                    findViewById<QuantitySelectorView>(R.id.list_row_quantity)?.value == 2 &&
                    findViewById<View>(R.id.editor_compare)?.isEnabled == true
            }
            capture("08-list-editor")
            scenario.click(R.id.sc_quantity_increase)
            scenario.await {
                val quantity = findViewById<QuantitySelectorView>(R.id.list_row_quantity)
                quantity?.isEnabled == true && quantity.value == 3
            }
            scenario.click(R.id.list_row_detail)
            scenario.await { findViewById<View>(R.id.editor_note_panel)?.visibility == View.VISIBLE }
            scenario.setText(R.id.editor_note_input, "ללא לקטוז")
            capture("08-note")
            scenario.click(R.id.editor_note_save)
            scenario.await { findViewById<TextView>(R.id.list_row_detail)?.text?.toString() == "ללא לקטוז" }
            scenario.click(R.id.editor_menu)
            capture("08-menu")
            scenario.click(R.id.editor_budget_action)
            scenario.await { findViewById<EditText>(R.id.comparison_amount)?.isShown == true }
            scenario.setText(R.id.comparison_amount, "10001")
            scenario.await { findViewById<EditText>(R.id.comparison_amount)?.error != null }
            scenario.setText(R.id.comparison_amount, "250")
            scenario.click(R.id.btn_to_comparing)
            scenario.await {
                val host = supportFragmentManager.findFragmentById(R.id.nav_host_fragment) as NavHostFragment
                host.navController.currentDestination?.id == R.id.resultsFragment &&
                    host.navController.currentBackStackEntry?.arguments?.getString("comparisonId") != null
            }
            scenario.await {
                val content = findViewById<LinearLayout>(R.id.flow_content)
                content != null && content.childCount >= 4
            }
            scenario.onActivity {
                val host = it.supportFragmentManager.findFragmentById(R.id.nav_host_fragment) as NavHostFragment
                host.navController.popBackStack(R.id.listEditorFragment, false)
            }
            scenario.await { findViewById<LinearLayout>(R.id.editor_items)?.childCount == 2 }
            scenario.onActivity { activity ->
                val row = activity.findViewById<LinearLayout>(R.id.editor_items).getChildAt(1)
                activity.getSystemService(android.view.inputmethod.InputMethodManager::class.java)
                    .hideSoftInputFromWindow(row.windowToken, 0)
                row.post { row.requestRectangleOnScreen(android.graphics.Rect(0, 0, row.width, row.height), true) }
            }
            scenario.await {
                val row = findViewById<LinearLayout>(R.id.editor_items)?.getChildAt(1)
                val rect = android.graphics.Rect()
                row != null && row.isLaidOut && row.getGlobalVisibleRect(rect) &&
                    rect.height() == row.height && rect.width() == row.width && row.width > 0
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.swipeSecondRow()
            scenario.await {
                val entries = findViewById<LinearLayout>(R.id.editor_items)
                entries?.getChildAt(1)?.findViewById<View>(R.id.list_row_remove)?.visibility == View.VISIBLE
            }
            capture("08-swipe")
            clickText(R.string.editor_swipe_delete)
            clickText(R.string.list_remove)
            scenario.await { findViewById<LinearLayout>(R.id.editor_items)?.childCount == 1 }
            scenario.click(R.id.editor_menu)
            scenario.click(R.id.editor_rename_action)
            scenario.await { findViewById<View>(R.id.list_action_confirm)?.isEnabled == true }
            scenario.setText(R.id.list_action_name, " ")
            scenario.click(R.id.list_action_confirm)
            scenario.await { findViewById<TextInputLayout>(R.id.list_action_name_layout)?.error != null }
            scenario.setText(R.id.list_action_name, "רשימה בדוקה")
            capture("08-rename")
            scenario.click(R.id.list_action_confirm)
            scenario.await { findViewById<TextView>(R.id.list_title)?.text?.toString() == "רשימה בדוקה" }
            scenario.click(R.id.editor_menu)
            scenario.click(R.id.editor_delete_action)
            scenario.await { findViewById<View>(R.id.list_action_confirm)?.isEnabled == true }
            capture("08-delete-list")
            scenario.click(R.id.list_action_confirm)
            scenario.await { findViewById<View>(R.id.home_counts) != null }
        }
    }

    private fun clickText(text: Int) {
        val label = InstrumentationRegistry.getInstrumentation().targetContext.getString(text)
        var node = findNode { it.text?.toString() == label }
        while (!node.isClickable) node = requireNotNull(node.parent)
        assertTrue(node.performAction(AccessibilityNodeInfo.ACTION_CLICK))
    }

    private fun findNode(matches: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo {
        fun search(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
            if (matches(node)) return node
            return (0 until node.childCount).firstNotNullOfOrNull { node.getChild(it)?.let(::search) }
        }
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val deadline = SystemClock.elapsedRealtime() + 5_000
        do {
            automation.rootInActiveWindow?.let(::search)?.let { return it }
            SystemClock.sleep(100)
        } while (SystemClock.elapsedRealtime() < deadline)
        throw AssertionError("Expected menu or dialog control was not visible")
    }

    private fun ActivityScenario<MainActivity>.swipeSecondRow() {
        val location = IntArray(2)
        var distance = 0
        onActivity {
            val row = it.findViewById<LinearLayout>(R.id.editor_items).getChildAt(1)
            row.getLocationOnScreen(location)
            location[1] += row.height / 3
            location[0] += row.width / 4
            distance = row.width / 2
        }
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val down = SystemClock.uptimeMillis()
        for (step in 0..6) {
            val action = when (step) {
                0 -> MotionEvent.ACTION_DOWN
                6 -> MotionEvent.ACTION_UP
                else -> MotionEvent.ACTION_MOVE
            }
            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action,
                location[0] + distance * step / 6f, location[1].toFloat(), 0)
            event.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
            try {
                assertTrue(automation.injectInputEvent(event, true))
            } finally {
                event.recycle()
            }
            SystemClock.sleep(12)
        }
    }

    private fun ActivityScenario<MainActivity>.setText(id: Int, value: String) {
        onActivity { it.findViewById<EditText>(id).setText(value) }
    }

    private fun ActivityScenario<MainActivity>.click(id: Int) {
        onActivity { assertTrue(it.findViewById<View>(id).performClick()) }
    }

    private fun ActivityScenario<MainActivity>.await(timeoutMs: Long = 30_000, condition: MainActivity.() -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        do {
            var matched = false
            onActivity { matched = it.condition() }
            if (matched) return
            SystemClock.sleep(100)
        } while (SystemClock.elapsedRealtime() < deadline)
        throw AssertionError("Timed out waiting for the expected SmartCart screen state")
    }

    private fun capture(name: String) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.waitForIdleSync()
        SystemClock.sleep(400)
        val screenshot = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
        val directory = File(instrumentation.targetContext.filesDir, "smartcart-review").apply { mkdirs() }
        File(directory, "$name.png").outputStream().use { screenshot.compress(Bitmap.CompressFormat.PNG, 100, it) }
        screenshot.recycle()
    }
}
