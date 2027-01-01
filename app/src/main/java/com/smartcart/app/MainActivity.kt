package com.smartcart.app

import android.os.Bundle
import android.view.View
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.navigation.NavController
import androidx.navigation.fragment.NavHostFragment
import androidx.navigation.navOptions
import com.google.android.material.button.MaterialButton

class MainActivity : AppCompatActivity() {

    /** ארבעת המסכים הראשיים שבסרגל התחתון: כפתור בסרגל → המסך שהוא פותח. */
    private val tabs = listOf(
        R.id.tab_home to R.id.homeFragment,
        R.id.tab_lists to R.id.myListsFragment,
        R.id.tab_shared to R.id.sharedListsFragment,
        R.id.tab_profile to R.id.profileFragment,
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_main)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }
        val host = supportFragmentManager.findFragmentById(R.id.nav_host_fragment) as NavHostFragment
        setUpTabs(host.navController)
    }

    /**
     * מחבר את הסרגל התחתון לניווט: הסרגל מופיע רק בארבעת המסכים הראשיים,
     * הכפתור של המסך הנוכחי צבוע בירוק, ולחיצה על כפתור עוברת למסך שלו.
     */
    private fun setUpTabs(nav: NavController) {
        val bar = findViewById<View>(R.id.main_tabs)
        val selected = ContextCompat.getColor(this, R.color.sc_mint_primary)
        val normal = ContextCompat.getColor(this, R.color.sc_ink_soft)
        tabs.forEach { (button, destination) ->
            findViewById<View>(button).setOnClickListener { openTab(nav, destination) }
        }
        nav.addOnDestinationChangedListener { _, destination, _ ->
            bar.isVisible = tabs.any { it.second == destination.id }
            tabs.forEach { (button, target) ->
                findViewById<MaterialButton>(button).setTextColor(if (target == destination.id) selected else normal)
            }
        }
    }

    /**
     * פותח מסך ראשי מהסרגל. מסך הבית נשאר תמיד מתחת, כך ש"חזרה" ממסך ראשי מחזירה לבית
     * ולא מצטברים עותקים של אותו מסך.
     */
    private fun openTab(nav: NavController, destination: Int) {
        if (nav.currentDestination?.id == destination) return
        if (destination == R.id.homeFragment) {
            nav.popBackStack(R.id.homeFragment, false)
            return
        }
        nav.navigate(destination, null, navOptions {
            popUpTo(R.id.homeFragment) { inclusive = false }
            launchSingleTop = true
        })
    }
}
