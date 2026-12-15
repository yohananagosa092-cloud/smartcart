package com.smartcart.app.data

import android.content.Context
import com.smartcart.app.data.auth.AuthRepository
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
     * true = הפרופיל, הרשימות, הפריטים, קטלוג המוצרים והרשתות מגיעים מ-Firestore (משימות 18, 31);
     * ההשוואה והשיתוף עדיין מנתוני הדמה.
     * הודלק באינטגרציה 1 (07.12.2026): כללי האבטחה (משימה 28) פרוסים מ-06.12,
     * ו-ingestPrices כבר מילאה את products ו-chains. false = הכל מנתוני הדמה, למשל לעבודה בלי אינטרנט.
     */
    private const val USE_FIRESTORE = true

    private val dataSource: DataSource by lazy {
        if (USE_FIRESTORE) FirestoreDataSource(demo = FakeDataSource()) else FakeDataSource()
    }

    /** ה-Context של האפליקציה. SmartCartApp מכניסה אותו כשהאפליקציה נפתחת. */
    private lateinit var appContext: Context

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    /** מסד הנתונים שבטלפון (Room, משימה 24). נפתח רק בפעם הראשונה שצריך אותו. */
    private val database by lazy { AppDatabase.create(appContext) }

    /** המוצרים האחרונים והיסטוריית החיפוש (משימה 24). */
    val cacheRepository by lazy { CacheRepository(database.cacheDao()) }

    /** האימות כבר עובד מול Firebase Authentication של הפרויקט (משימה 12). */
    val authRepository by lazy { AuthRepository(FirebaseAuthService()) }

    val userRepository by lazy { UserRepository(dataSource) }
    val listRepository by lazy { ListRepository(dataSource) }
    val itemRepository by lazy { ItemRepository(dataSource) }
    val sharingRepository by lazy { SharingRepository(dataSource) }
    val productRepository by lazy { ProductRepository(dataSource) }
    val comparisonRepository by lazy { ComparisonRepository(dataSource) }
}
