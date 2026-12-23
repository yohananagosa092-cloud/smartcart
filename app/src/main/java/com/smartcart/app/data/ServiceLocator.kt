package com.smartcart.app.data

import android.content.Context
import com.smartcart.app.data.auth.AuthRepository
import com.smartcart.app.data.auth.AuthService
import com.smartcart.app.data.auth.FirebaseAuthService
import com.smartcart.app.data.local.AppDatabase
import com.smartcart.app.data.repository.CacheRepository
import com.smartcart.app.data.repository.ComparisonRepository
import com.smartcart.app.data.repository.ItemRepository
import com.smartcart.app.data.repository.ListRepository
import com.smartcart.app.data.repository.ProductRepository
import com.smartcart.app.data.repository.SharingRepository
import com.smartcart.app.data.repository.UserRepository
import com.smartcart.app.data.source.DataSource
import com.smartcart.app.data.source.FakeDataSource
import com.smartcart.app.data.source.FirestoreDataSource

/**
 * המקום היחיד שבו נבחר מקור הנתונים, ומכאן ה-ViewModels מקבלים את ה-Repositories.
 * המתג [USE_FIRESTORE] בוחר בין Firestore לבין מקור הנתונים המדומה, בשורה אחת.
 */
object ServiceLocator {

    /**
     * true = כל הנתונים מגיעים מ-Firebase, כולל ההשוואה והשיתוף.
     * הודלק באינטגרציה 1 (07.12.2026). false = הכל מנתוני הדמה, למשל לעבודה בלי אינטרנט.
     */
    private const val USE_FIRESTORE = true

    /** מקור נתונים ושירות אימות שבדיקות המכשיר מכניסות במקום האמיתיים. באפליקציה עצמה הם null. */
    private var sourceOverride: DataSource? = null
    private var authOverride: AuthService? = null

    // lazy: נוצר רק בפעם הראשונה שצריך אותו, ואז כולם משתמשים באותו אחד
    private val dataSource: DataSource by lazy {
        sourceOverride ?: if (USE_FIRESTORE) FirestoreDataSource() else FakeDataSource()
    }

    /**
     * לבדיקות מכשיר בלבד: מחליפה את Firebase בנתוני דמה. קוראים לה לפני שהמסך הראשון נפתח.
     * כל בדיקות המכשיר רצות באותו תהליך, וה-Repositories נוצרים פעם אחת (lazy).
     * לכן רק הקריאה הראשונה נקלטת. בדיקה שמגיעה אחריה מקבלת את אותם נתוני דמה דרך [testSource] ו-[testAuth].
     */
    @androidx.annotation.VisibleForTesting
    fun installTestSource(source: DataSource, auth: AuthService) {
        if (sourceOverride != null) return
        authOverride = auth
        sourceOverride = source
    }

    /** לבדיקות מכשיר (משימה 62): נתוני הדמה ושירות האימות המדומה שהותקנו, או null באפליקציה עצמה. */
    @get:androidx.annotation.VisibleForTesting
    val testSource: DataSource? get() = sourceOverride

    @get:androidx.annotation.VisibleForTesting
    val testAuth: AuthService? get() = authOverride

    /** ה-Context של האפליקציה. SmartCartApp מכניסה אותו כשהאפליקציה נפתחת. */
    private lateinit var appContext: Context

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    /**
     * המטמון שבטלפון (Room, משימה 24): המוצרים האחרונים והיסטוריית החיפוש.
     * לכל משתמשת יש קובץ משלה, כדי שמי שמתחברת אחריה באותו טלפון לא תראה את החיפושים שלה.
     */
    private var opened: Pair<String, AppDatabase>? = null
    val cacheRepository: CacheRepository
        @Synchronized get() {
            val uid = requireNotNull(dataSource.currentUid())
            if (opened?.first != uid) {
                opened?.second?.close()
                opened = uid to AppDatabase.create(appContext, uid)
            }
            return CacheRepository(requireNotNull(opened).second.cacheDao())
        }

    /** האימות כבר עובד מול Firebase Authentication של הפרויקט (משימה 12). */
    val authRepository by lazy { AuthRepository(authOverride ?: FirebaseAuthService()) }

    val userRepository by lazy { UserRepository(dataSource) }
    val listRepository by lazy { ListRepository(dataSource) }
    val itemRepository by lazy { ItemRepository(dataSource) }
    val sharingRepository by lazy { SharingRepository(dataSource) }
    val productRepository by lazy { ProductRepository(dataSource) }
    val comparisonRepository by lazy { ComparisonRepository(dataSource) }
}
