package com.smartcart.app

import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.functions.FirebaseFunctions
import com.smartcart.app.data.auth.FirebaseAuthService
import com.smartcart.app.data.model.ComparisonMode
import com.smartcart.app.data.repository.*
import com.smartcart.app.data.source.FirestoreDataSource
import com.smartcart.app.viewmodel.compare.ResultsViewModel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.util.UUID

/** Opt in explicitly with the dev alias. Never use the primary user's session. */
class DevIntegrationTest {
    @Test fun liveBasket() {
        val args = InstrumentationRegistry.getArguments()
        val project = args.getString("devProject")
        assumeTrue(project != null && project == FirebaseApp.getInstance().options.projectId &&
            args.getString("prodProject") != null && project != args.getString("prodProject"))
        val app = FirebaseApp.initializeApp(InstrumentationRegistry.getInstrumentation().targetContext,
            FirebaseApp.getInstance().options, "integration-" + UUID.randomUUID())
        val auth = FirebaseAuth.getInstance(app)
        val db = FirebaseFirestore.getInstance(app)
        val source = FirestoreDataSource(db, auth, FirebaseFunctions.getInstance(app, "europe-west1"))
        val service = FirebaseAuthService(auth)
        val email = UUID.randomUUID().toString() + "@example.com"
        val password = UUID.randomUUID().toString() + "Aa1!"
        runBlocking {
            try {
                withTimeout(120_000) {
                    val user = service.signUp("Integration Test", email, password)
                    service.signOut()
                    assertEquals(user.uid, service.signIn(email, password).uid)
                    Log.i("SmartCartDev", "Auth passed")
                    val products = ProductRepository(source)
                    val page = products.page(null).getOrThrow()
                    assertTrue(page.isNotEmpty())
                    val product = page.firstOrNull { it.prices.size == 5 } ?: page.first()
                    Log.i("SmartCartDev", "Catalog passed")
                    val lists = ListRepository(source)
                    val items = ItemRepository(source)
                    val list = lists.createList("Integration test 2026-12-16").getOrThrow()
                    try {
                        val row = items.addProduct(list.id, product).getOrThrow()
                        items.changeQuantity(list.id, row, 2).getOrThrow()
                        items.changeNote(list.id, row, "integration").getOrThrow()
                        lists.renameList(list.id, "Integration test 2026-12-16 edited").getOrThrow()
                        assertTrue(lists.ownedLists().getOrThrow().any { it.id == list.id })
                        val saved = items.items(list.id).getOrThrow().single()
                        assertEquals(2, saved.quantity)
                        assertEquals("integration", saved.note)
                        Log.i("SmartCartDev", "Create edit reload passed")
                        val repo = ComparisonRepository(source)
                        val id = repo.createComparison(list.id, ComparisonMode.BUDGET, 100).getOrThrow()
                        repo.runComparison(list.id, id).getOrThrow()
                        val result = requireNotNull(ResultsViewModel(repo).result(list.id, id))
                        assertTrue(result.totals.isNotEmpty() || result.missingItems.isNotEmpty())
                        Log.i("SmartCartDev", "Comparison passed: chains=" + result.totals.size)
                    } finally {
                        items.items(list.id).getOrNull()?.forEach { items.removeItem(list.id, it.id) }
                        Log.i("SmartCartDev", "List cleanup=" + lists.deleteList(list.id).getOrDefault(false))
                    }
                }
            } finally {
                auth.currentUser?.delete()?.await()
                Log.i("SmartCartDev", "Auth cleanup finished")
                db.terminate().await()
                app.delete()
            }
        }
    }
}
