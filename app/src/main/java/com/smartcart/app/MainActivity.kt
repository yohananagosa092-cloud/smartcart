package com.smartcart.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.os.bundleOf
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.navigation.fragment.NavHostFragment
import com.smartcart.app.data.ServiceLocator
import com.smartcart.app.ui.sharing.invitationToken

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_main)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }
    }

    /**
     * משימה 53: קישור הזמנה שנלחץ כשהאפליקציה כבר פתוחה (launchMode="singleTask" במניפסט).
     * משתמשת מחוברת עם מייל מאומת עוברת ישר למסך 16 (הצטרפות לרשימה).
     * אחרת הקישור נשמר ב-intent, ומסך הבית יפתח אותו אחרי ההתחברות, כמו בפתיחה רגילה.
     */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val token = invitationToken(intent.data) ?: return
        val user = ServiceLocator.authRepository.currentUser()
        if (user == null || !user.isEmailVerified) return
        intent.data = null // שלא ייפתח שוב כשחוזרים למסך הבית
        val host = supportFragmentManager.findFragmentById(R.id.nav_host_fragment) as NavHostFragment
        host.navController.navigate(R.id.joinListFragment, bundleOf("token" to token))
    }
}
