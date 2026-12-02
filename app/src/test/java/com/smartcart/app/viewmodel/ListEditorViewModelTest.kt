package com.smartcart.app.viewmodel

import androidx.arch.core.executor.testing.InstantTaskExecutorRule
import com.smartcart.app.data.ErrorCode
import com.smartcart.app.data.model.ComparisonMode
import com.smartcart.app.data.repository.ComparisonRepository
import com.smartcart.app.data.repository.ItemRepository
import com.smartcart.app.data.repository.ListRepository
import com.smartcart.app.data.repository.ProductRepository
import com.smartcart.app.data.repository.SharingRepository
import com.smartcart.app.data.repository.UserRepository
import com.smartcart.app.data.source.FakeDataSource
import com.smartcart.app.viewmodel.lists.ListEditorViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * בדיקות ל-ViewModel של מסך 10 · עריכת רשימה (משימה 27): עדכון בזמן אמת, כמות, הערה, הסרה,
 * פעולות של בעלת הרשימה בלבד, התקציב והכפתור "השווי בין רשתות".
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ListEditorViewModelTest {

    /** LiveData מתעדכן מיד, בלי ה-Main thread של אנדרואיד. */
    @get:Rule
    val instantLiveData = InstantTaskExecutorRule()

    private val source = FakeDataSource(delayMs = 0, seed = false)
    private val lists = ListRepository(source)
    private val items = ItemRepository(source)
    private val products = ProductRepository(source)
    private val users = UserRepository(source)
    private val sharing = SharingRepository(source)
    private val comparisons = ComparisonRepository(source)

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher()) // viewModelScope רץ מיד בבדיקה
        signIn(OWNER, "יסכה נגוסה")
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun state(vm: ListEditorViewModel) = vm.state.value!!

    private fun signIn(uid: String, name: String) = runBlocking {
        source.signedInUid = uid
        users.createProfile(name, "$uid@test.com").getOrThrow()
    }

    private fun newList(name: String = "קנייה שבועית"): String = runBlocking { lists.createList(name).getOrThrow().id }

    /** מוסיפה לרשימה את המוצר הראשון שנמצא בחיפוש. */
    private fun addProduct(listId: String, query: String) = runBlocking {
        items.addProduct(listId, products.search(query).getOrThrow().first()).getOrThrow()
    }

    private fun openEditor(listId: String) = ListEditorViewModel(lists, items, sharing).apply { load(listId) }

    /** אורנאל מצטרפת לרשימה דרך קישור ההזמנה, ואז יסכה מתחברת חזרה. */
    private fun ornealJoins(listId: String) = runBlocking {
        val link = sharing.createInviteLink(listId).getOrThrow()
        signIn(EDITOR, "אורנאל דהן")
        sharing.joinList(link.substringAfterLast('/')).getOrThrow()
        source.signedInUid = OWNER
    }

    @Test
    fun loadingShowsTheNameTheItemsAndTheOwner() {
        val listId = newList()
        addProduct(listId, "חלב")
        addProduct(listId, "לחם")

        val vm = openEditor(listId)

        assertEquals("קנייה שבועית", state(vm).name)
        assertEquals(2, state(vm).items.size)
        assertTrue(state(vm).isOwner)
        assertEquals(listOf("ינ"), state(vm).memberInitials)
    }

    @Test
    fun compareIsEnabledOnlyWhenTheListHasItems() {
        val listId = newList()
        val vm = openEditor(listId)
        assertFalse(state(vm).canCompare)

        addProduct(listId, "חלב")

        assertTrue(state(vm).canCompare)
    }

    @Test
    fun changesByAnotherMemberAppearInRealTime() {
        val listId = newList()
        ornealJoins(listId)
        val vm = openEditor(listId)
        assertEquals(listOf("ינ", "אד"), state(vm).memberInitials)

        // אורנאל מוסיפה פריט מהטלפון שלה; המסך של יסכה מתעדכן לבד
        source.signedInUid = EDITOR
        addProduct(listId, "ביצים")
        source.signedInUid = OWNER

        assertEquals(1, state(vm).items.size)
        assertTrue(state(vm).isOwner)
    }

    @Test
    fun quantityChangesStayBetween1And999() {
        val listId = newList()
        addProduct(listId, "חלב")
        val vm = openEditor(listId)

        vm.decrease(state(vm).items.single())
        assertEquals("cannot go below 1", 1, state(vm).items.single().quantity)

        vm.increase(state(vm).items.single())
        assertEquals(2, state(vm).items.single().quantity)

        vm.changeQuantity(state(vm).items.single(), 999)
        assertEquals(999, state(vm).items.single().quantity)

        vm.increase(state(vm).items.single())
        assertEquals("cannot go above 999", 999, state(vm).items.single().quantity)
    }

    @Test
    fun aNoteIsSavedOnTheItem() {
        val listId = newList()
        addProduct(listId, "חלב")
        val vm = openEditor(listId)

        vm.changeNote(state(vm).items.single(), "ללא לקטוז")

        assertEquals("ללא לקטוז", state(vm).items.single().note)
    }

    @Test
    fun removingAnItemTakesItOffTheList() {
        val listId = newList()
        addProduct(listId, "חלב")
        addProduct(listId, "לחם")
        val vm = openEditor(listId)

        vm.removeItem(state(vm).items.first())

        assertEquals(1, state(vm).items.size)
    }

    @Test
    fun theOwnerCanRenameTheList() {
        val listId = newList()
        val vm = openEditor(listId)

        vm.rename("פסח 2027")

        assertEquals("פסח 2027", state(vm).name)
        assertFalse(state(vm).nameError)
    }

    @Test
    fun aNameLongerThan40CharactersIsRejected() {
        val listId = newList()
        val vm = openEditor(listId)

        vm.rename("א".repeat(41))
        assertTrue(state(vm).nameError)
        vm.rename("   ")
        assertTrue(state(vm).nameError)

        assertEquals("קנייה שבועית", state(vm).name)
    }

    @Test
    fun aMemberWhoIsNotTheOwnerCannotRenameOrDelete() {
        val listId = newList()
        ornealJoins(listId)
        source.signedInUid = EDITOR

        val vm = openEditor(listId)
        assertFalse(state(vm).isOwner)

        vm.rename("השם של אורנאל")
        vm.deleteList()

        assertEquals("קנייה שבועית", state(vm).name)
        assertFalse(state(vm).closed)
        assertEquals(1, runBlocking { lists.myLists().getOrThrow() }.size)
    }

    @Test
    fun deletingTheListClosesTheScreen() {
        val listId = newList()
        val vm = openEditor(listId)

        vm.deleteList()

        assertTrue(state(vm).closed)
        assertNull(runBlocking { lists.getList(listId).getOrThrow() })
    }

    @Test
    fun theBudgetOfTheLastComparisonIsShownWithWhatIsLeft() {
        val listId = newList()
        addProduct(listId, "חלב")
        val vm = openEditor(listId)
        assertNull("no budget before a budget comparison", state(vm).budget)

        runBlocking { comparisons.startComparison(listId, ComparisonMode.BUDGET, 250).getOrThrow() }

        val list = runBlocking { lists.getList(listId).getOrThrow()!! }
        assertEquals(250, state(vm).budget)
        assertEquals(250 - list.lastCheapestTotal!!, state(vm).budgetLeft!!, 0.001)
    }

    @Test
    fun aComparisonByListShowsNoBudget() {
        val listId = newList()
        addProduct(listId, "חלב")
        val vm = openEditor(listId)

        runBlocking { comparisons.startComparison(listId, ComparisonMode.LIST).getOrThrow() }

        assertNull(state(vm).budget)
        assertNull(state(vm).budgetLeft)
    }

    @Test
    fun anErrorFromTheServerIsShown() {
        val listId = newList()
        addProduct(listId, "חלב")
        val vm = openEditor(listId)

        // משתמשת שאינה משתתפת ברשימה (למשל אחרי שהוסרה ממנה) מנסה לשנות כמות, וכללי האבטחה דוחים
        val item = state(vm).items.single()
        source.signedInUid = "stranger"
        vm.increase(item)

        assertEquals(ErrorCode.NOT_MEMBER, state(vm).error)
        vm.onErrorShown()
        assertNull(state(vm).error)
    }

    private companion object {
        const val OWNER = "yiska"
        const val EDITOR = "orneal"
    }
}
