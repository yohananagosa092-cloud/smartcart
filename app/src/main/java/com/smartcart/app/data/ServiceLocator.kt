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
import com.smartcart.app.data.source.FirestoreDataSource

object ServiceLocator {
    private var sourceOverride: DataSource? = null
    private var authOverride: AuthService? = null
    private val dataSource: DataSource by lazy { sourceOverride ?: FirestoreDataSource() }

    @androidx.annotation.VisibleForTesting
    fun installTestSource(source: DataSource, auth: AuthService) {
        authOverride = auth
        sourceOverride = source
    }

    /** ה-Context של האפליקציה. SmartCartApp מכניסה אותו כשהאפליקציה נפתחת. */
    private lateinit var appContext: Context

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    /** מסד הנתונים שבטלפון (Room, משימה 24). נפתח רק בפעם הראשונה שצריך אותו. */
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
