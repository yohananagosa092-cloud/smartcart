package com.smartcart.app.viewmodel

import androidx.arch.core.executor.testing.InstantTaskExecutorRule
import com.smartcart.app.data.ErrorCode
import com.smartcart.app.data.model.ComparisonMode
import com.smartcart.app.data.repository.ComparisonRepository
import com.smartcart.app.data.repository.ItemRepository
import com.smartcart.app.data.repository.ListRepository
import com.smartcart.app.data.repository.ProductRepository
import com.smartcart.app.data.source.FakeDataSource
import com.smartcart.app.viewmodel.compare.ComparisonTypeViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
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

/** בדיקות ל-ViewModel של מסך 11 · סוג ההשוואה (משימה 27): מצב התקציב והתחלת ההשוואה. */
@OptIn(ExperimentalCoroutinesApi::class)
class ComparisonTypeViewModelTest {

    /** LiveData מתעדכן מיד, בלי ה-Main thread של אנדרואיד. */
    @get:Rule
    val instantLiveData = InstantTaskExecutorRule()

    private val source = FakeDataSource(delayMs = 0, seed = false)
    private val lists = ListRepository(source)
    private val items = ItemRepository(source)
    private val products = ProductRepository(source)
    private val comparisons = ComparisonRepository(source)

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher()) // viewModelScope רץ מיד בבדיקה

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun newViewModel() = ComparisonTypeViewModel(lists, comparisons)

    private fun state(vm: ComparisonTypeViewModel) = vm.state.value!!

    /** רשימה עם חלב, לחם וביצים (כל השלושה נמצאים בכל חמש הרשתות). */
    private fun listWithItems(): String = runBlocking {
        val list = lists.createList("קניות").getOrThrow()
        for (query in listOf("חלב", "לחם", "ביצים")) {
            items.addProduct(list.id, products.search(query).getOrThrow().first()).getOrThrow()
        }
        list.id
    }

    @Test
    fun withoutAPreviousBudgetTheDefaultIsByList() {
        val vm = newViewModel()
        vm.load(listWithItems())

        assertEquals(ComparisonMode.LIST, state(vm).mode)
        assertFalse(state(vm).budgetVisible)
        assertTrue(state(vm).canStart)
    }

    @Test
    fun theDefaultIsTheBudgetOfThePreviousComparison() {
        val listId = listWithItems()
        runBlocking { comparisons.startComparison(listId, ComparisonMode.BUDGET, 250).getOrThrow() }

        val vm = newViewModel()
        vm.load(listId)

        assertEquals(ComparisonMode.BUDGET, state(vm).mode)
        assertEquals("250", state(vm).budgetText)
        assertTrue(state(vm).canStart)
    }

    @Test
    fun budgetMustBeAWholeNumberFrom1To10000() {
        val vm = newViewModel()
        vm.load(listWithItems())
        vm.chooseMode(ComparisonMode.BUDGET)

        // שדה ריק: אין הודעת שגיאה, אבל אי אפשר להתחיל
        assertTrue(state(vm).budgetVisible)
        assertFalse(state(vm).budgetError)
        assertFalse(state(vm).canStart)

        for (bad in listOf("0", "10001", "12.5", "abc", "-5")) {
            vm.onBudgetTyped(bad)
            assertTrue("\"$bad\" should be rejected", state(vm).budgetError)
            assertFalse(state(vm).canStart)
        }
        for (good in listOf("1", "250", "10000")) {
            vm.onBudgetTyped(good)
            assertFalse("\"$good\" should be accepted", state(vm).budgetError)
            assertTrue(state(vm).canStart)
        }
    }

    @Test
    fun aQuickAmountFillsTheBudget() {
        val vm = newViewModel()
        vm.load(listWithItems())
        vm.chooseMode(ComparisonMode.BUDGET)

        vm.chooseQuickAmount(400)

        assertEquals("400", state(vm).budgetText)
        assertTrue(state(vm).canStart)
        assertEquals(listOf(150, 250, 400, 600), vm.quickAmounts)
    }

    @Test
    fun switchingBackToByListIgnoresAWrongBudget() {
        val vm = newViewModel()
        vm.load(listWithItems())
        vm.chooseMode(ComparisonMode.BUDGET)
        vm.onBudgetTyped("0")
        assertFalse(state(vm).canStart)

        vm.chooseMode(ComparisonMode.LIST)

        assertFalse(state(vm).budgetError)
        assertTrue(state(vm).canStart)
    }

    @Test
    fun startingABudgetComparisonCreatesItWithTheBudget() {
        val vm = newViewModel()
        vm.load(listWithItems())
        vm.chooseMode(ComparisonMode.BUDGET)
        vm.onBudgetTyped("32")

        vm.start()

        val id = state(vm).comparisonId
        assertNotNull(id)
        assertFalse(state(vm).loading)
        val saved = runBlocking { comparisons.comparison(id!!).getOrThrow()!! }
        assertEquals(ComparisonMode.BUDGET, saved.mode)
        assertEquals(32, saved.budget)
        assertNotNull(saved.result!!.budgetLeft) // בהשוואה לפי תקציב מחושב כמה נשאר בכל רשת
    }

    @Test
    fun anEmptyListShowsAnErrorAndDoesNotMoveOn() {
        val vm = newViewModel()
        vm.load(runBlocking { lists.createList("ריקה").getOrThrow().id })

        vm.start()

        assertEquals(ErrorCode.LIST_EMPTY, state(vm).error)
        assertNull(state(vm).comparisonId)
        assertFalse(state(vm).loading)
    }
}
