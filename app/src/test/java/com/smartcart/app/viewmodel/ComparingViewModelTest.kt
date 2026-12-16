package com.smartcart.app.viewmodel

import androidx.arch.core.executor.testing.InstantTaskExecutorRule
import com.smartcart.app.data.ErrorCode
import com.smartcart.app.data.model.ComparisonMode
import com.smartcart.app.data.model.ComparisonStatus
import com.smartcart.app.data.repository.ComparisonRepository
import com.smartcart.app.data.repository.ItemRepository
import com.smartcart.app.data.repository.ListRepository
import com.smartcart.app.data.repository.ProductRepository
import com.smartcart.app.data.source.DataSource
import com.smartcart.app.data.source.FakeDataSource
import com.smartcart.app.viewmodel.compare.ComparingState
import com.smartcart.app.viewmodel.compare.ComparingViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** בדיקות ל-ViewModel של מסך 12 · חישוב ההשוואה (משימה 40): השלבים, שגיאה, 30 שניות ו"נסי שוב". */
@OptIn(ExperimentalCoroutinesApi::class)
class ComparingViewModelTest {

    /** LiveData מתעדכן מיד, בלי ה-Main thread של אנדרואיד. */
    @get:Rule
    val instantLiveData = InstantTaskExecutorRule()

    /** נתוני הדמה: מקור נתונים בזיכרון, בלי השהיה ובלי רשימה לדוגמה, וה-Repositories שעובדים מולו. */
    private val source = FakeDataSource(delayMs = 0, seed = false)
    private val lists = ListRepository(source)
    private val items = ItemRepository(source)
    private val products = ProductRepository(source)
    private val comparisons = ComparisonRepository(source)

    /** "השעון" של הבדיקה: מאפשר לקפוץ 30 שניות קדימה בלי לחכות באמת. */
    private val clock = TestCoroutineScheduler()

    /** לפני כל בדיקה: viewModelScope רץ על Dispatcher של בדיקות, עם השעון שלנו. */
    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher(clock))

    /** אחרי כל בדיקה: מחזירים את ה-Dispatcher הרגיל, כדי שבדיקה אחת לא תשפיע על הבאה. */
    @After
    fun tearDown() = Dispatchers.resetMain()

    /** המצב הנוכחי של המסך. */
    private fun state(vm: ComparingViewModel): ComparingState = vm.state.value!!

    /** רשימה עם חלב, לחם וביצים. */
    private fun listWithItems(): String = runBlocking {
        val list = lists.createList("קניות").getOrThrow()
        for (query in listOf("חלב", "לחם", "ביצים")) {
            items.addProduct(list.id, products.search(query).getOrThrow().first()).getOrThrow()
        }
        list.id
    }

    /** השוואה רגילה: המסך מגיע לשלב 5, ארבעת השלבים מסומנים כהושלמו, ועוברים לתוצאות. */
    @Test
    fun aComparisonThatSucceedsReachesTheLastStepAndMovesToResults() {
        val listId = listWithItems()
        val id = runBlocking { comparisons.createComparison(listId, ComparisonMode.LIST).getOrThrow() }
        val vm = ComparingViewModel(comparisons)

        vm.start(listId, id)

        assertEquals(5, state(vm).step)
        assertEquals(4, state(vm).completedSteps)
        assertEquals(id, state(vm).doneComparisonId)
        assertNull(state(vm).error)
    }

    /** השרת מסרב (הרשימה התרוקנה בינתיים): מוצגת שגיאה עם הסיבה, ולא עוברים לתוצאות. */
    @Test
    fun aRefusedComparisonShowsTheServerReason() {
        val listId = listWithItems()
        val id = runBlocking { comparisons.createComparison(listId, ComparisonMode.LIST).getOrThrow() }
        emptyList(listId) // מישהי מחקה את כל הפריטים אחרי שנוצרה ההשוואה
        val vm = ComparingViewModel(comparisons)

        vm.start(listId, id)

        assertEquals(ErrorCode.LIST_EMPTY, state(vm).error)
        assertNull(state(vm).doneComparisonId)
    }

    /** השרת לא עונה: אחרי 30 שניות מוצגת שגיאת זמן. */
    @Test
    fun noResultAfterThirtySecondsShowsATimeoutError() {
        // מקור נתונים שבו השרת "תקוע": הקריאה ל-compareBasket אף פעם לא חוזרת
        val stuck = object : DataSource by source {
            override suspend fun compareBasket(listId: String, comparisonId: String): ComparisonStatus =
                awaitCancellation()
        }
        val stuckComparisons = ComparisonRepository(stuck)
        val listId = listWithItems()
        val id = runBlocking { stuckComparisons.createComparison(listId, ComparisonMode.LIST).getOrThrow() }
        val vm = ComparingViewModel(stuckComparisons)

        vm.start(listId, id)
        clock.advanceTimeBy(ComparingViewModel.TIMEOUT_MS - 1) // שנייה לפני הסוף: עוד אין שגיאה
        assertNull(state(vm).error)
        clock.advanceTimeBy(2) // עברו 30 שניות

        assertEquals(ErrorCode.COMPARISON_TIMEOUT, state(vm).error)
    }

    /** "נסי שוב" אחרי שגיאה: נוצרת השוואה חדשה עם אותו תקציב, והפעם היא מצליחה. */
    @Test
    fun retryCreatesANewComparisonWithTheSameBudget() {
        val listId = listWithItems()
        val first = runBlocking { comparisons.createComparison(listId, ComparisonMode.BUDGET, 50).getOrThrow() }
        val removed = emptyList(listId)
        val vm = ComparingViewModel(comparisons)
        vm.start(listId, first)
        assertEquals(ErrorCode.LIST_EMPTY, state(vm).error)

        runBlocking { removed.forEach { items.addProduct(listId, it).getOrThrow() } } // הפריטים חזרו
        vm.retry()

        assertNull(state(vm).error)
        val second = state(vm).doneComparisonId
        assertNotNull(second)
        assertNotEquals(first, second) // השוואה חדשה, לא הישנה שנכשלה
        val saved = runBlocking { comparisons.comparison(second!!).getOrThrow()!! }
        assertEquals(ComparisonMode.BUDGET, saved.mode)
        assertEquals(50, saved.budget) // אותו תקציב כמו בניסיון הראשון
    }

    /** מוחקת את כל הפריטים מהרשימה ומחזירה את המוצרים שהיו בה, כדי שאפשר יהיה להחזיר אותם. */
    private fun emptyList(listId: String) = runBlocking {
        val current = items.items(listId).getOrThrow()
        current.forEach { items.removeItem(listId, it.id).getOrThrow() }
        current.map { item -> products.search(item.name).getOrThrow().first { it.barcode == item.barcode } }
    }
}
