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

    /** נתוני הדמה: מקור נתונים בזיכרון, בלי השהיה ובלי רשימה לדוגמה, וה-Repositories שעובדים מולו. */
    private val source = FakeDataSource(delayMs = 0, seed = false)
    private val lists = ListRepository(source)
    private val items = ItemRepository(source)
    private val products = ProductRepository(source)
    private val users = UserRepository(source)
    private val sharing = SharingRepository(source)
    private val comparisons = ComparisonRepository(source)

    /** לפני כל בדיקה: viewModelScope רץ על Dispatcher של בדיקות, שמריץ כל פעולה מיד. */
    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher()) // viewModelScope רץ מיד בבדיקה
        signIn(OWNER, "יסכה נגוסה")
    }

    /** אחרי כל בדיקה: מחזירים את ה-Dispatcher הרגיל, כדי שבדיקה אחת לא תשפיע על הבאה. */
    @After
    fun tearDown() = Dispatchers.resetMain()

    /** המצב הנוכחי של המסך. ה-!! אומר "אני בטוחה שיש ערך" (תמיד יש מצב התחלתי). */
    private fun state(vm: ListEditorViewModel) = vm.state.value!!

    /** מחברת משתמשת ויוצרת לה פרופיל (השם שלה מוצג ברשימות משותפות). */
    private fun signIn(uid: String, name: String) = runBlocking {
        source.signedInUid = uid
        users.createProfile(name, "$uid@test.com").getOrThrow()
    }

    /** יוצרת רשימה חדשה (של המשתמשת המחוברת) ומחזירה את המזהה שלה. */
    private fun newList(name: String = "קנייה שבועית"): String = runBlocking { lists.createList(name).getOrThrow().id }

    /** מוסיפה לרשימה את המוצר הראשון שנמצא בחיפוש. */
    /** מוסיפה לרשימה את המוצר הראשון שנמצא בחיפוש, כמו לחיצה על + במסך 09. */
    private fun addProduct(listId: String, query: String) = runBlocking {
        items.addProduct(listId, products.search(query).getOrThrow().first()).getOrThrow()
    }

    /** יוצרת ViewModel של מסך 10 ופותחת בו את הרשימה, כמו כשהמסך נפתח. */
    private fun openEditor(listId: String) = ListEditorViewModel(lists, items, sharing).apply { load(listId) }

    /** אורנאל מצטרפת לרשימה דרך קישור ההזמנה, ואז יסכה מתחברת חזרה. */
    private fun ornealJoins(listId: String) = runBlocking {
        val link = sharing.createInviteLink(listId).getOrThrow()
        signIn(EDITOR, "אורנאל דהן")
        sharing.joinList(link.substringAfterLast('/')).getOrThrow()
        source.signedInUid = OWNER
    }

    /** פתיחת רשימה: מוצגים השם, הפריטים, ראשי התיבות של המשתתפות, וזיהוי שהמשתמשת היא בעלת הרשימה. */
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

    /** הכפתור "השווי בין רשתות" מושבת ברשימה ריקה, ונהיה פעיל ברגע שנוסף פריט. */
    @Test
    fun compareIsEnabledOnlyWhenTheListHasItems() {
        val listId = newList()
        val vm = openEditor(listId)
        assertFalse(state(vm).canCompare)

        addProduct(listId, "חלב")

        assertTrue(state(vm).canCompare)
    }

    /** זמן אמת: משתתפת אחרת מוסיפה פריט מהטלפון שלה, והמסך שלי מתעדכן לבד בלי לרענן. */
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

    /** בורר הכמות: אי אפשר לרדת מתחת ל-1 או לעלות מעל 999, ושינוי בתוך הטווח נשמר. */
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

    /** הערה לפריט (למשל "ללא לקטוז") נשמרת ומוצגת. */
    @Test
    fun aNoteIsSavedOnTheItem() {
        val listId = newList()
        addProduct(listId, "חלב")
        val vm = openEditor(listId)

        vm.changeNote(state(vm).items.single(), "ללא לקטוז")

        assertEquals("ללא לקטוז", state(vm).items.single().note)
    }

    /** הסרת פריט מוציאה אותו מהרשימה, והשאר נשארים. */
    @Test
    fun removingAnItemTakesItOffTheList() {
        val listId = newList()
        addProduct(listId, "חלב")
        addProduct(listId, "לחם")
        val vm = openEditor(listId)

        vm.removeItem(state(vm).items.first())

        assertEquals(1, state(vm).items.size)
    }

    /** בעלת הרשימה יכולה לשנות את השם, והשם החדש מוצג. */
    @Test
    fun theOwnerCanRenameTheList() {
        val listId = newList()
        val vm = openEditor(listId)

        vm.rename("פסח 2027")

        assertEquals("פסח 2027", state(vm).name)
        assertFalse(state(vm).nameError)
    }

    /** שם לא תקין (41 תווים, או רק רווחים) נדחה: מוצגת שגיאה והשם הקודם נשאר. */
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

    /** משתתפת שאינה בעלת הרשימה לא יכולה לשנות שם או למחוק את הרשימה. */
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

    /** מחיקת הרשימה בידי בעלת הרשימה: הרשימה נמחקת והמסך נסגר. */
    @Test
    fun deletingTheListClosesTheScreen() {
        val listId = newList()
        val vm = openEditor(listId)

        vm.deleteList()

        assertTrue(state(vm).closed)
        assertNull(runBlocking { lists.getList(listId).getOrThrow() })
    }

    /** אחרי השוואה לפי תקציב של 250 ₪: מוצגים התקציב וכמה נשאר ממנו ברשת הזולה. */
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

    /** אחרי השוואה לפי רשימה (בלי תקציב): רכיב התקציב לא מוצג. */
    @Test
    fun aComparisonByListShowsNoBudget() {
        val listId = newList()
        addProduct(listId, "חלב")
        val vm = openEditor(listId)

        runBlocking { comparisons.startComparison(listId, ComparisonMode.LIST).getOrThrow() }

        assertNull(state(vm).budget)
        assertNull(state(vm).budgetLeft)
    }

    /**
     * כשהשרת דוחה פעולה כי המשתמשת כבר לא משתתפת (NOT_MEMBER), היא איבדה גישה:
     * המסך נסגר עם הודעה, במקום להציג שגיאה ולהישאר פתוח (משימה 59).
     */
    @Test
    fun aNotMemberRejectionClosesTheScreen() {
        val listId = newList()
        addProduct(listId, "חלב")
        val vm = openEditor(listId)

        // משתמשת שאינה משתתפת ברשימה (למשל אחרי שהוסרה ממנה) מנסה לשנות כמות, וכללי האבטחה דוחים
        val item = state(vm).items.single()
        source.signedInUid = "stranger"
        vm.increase(item)

        assertTrue(state(vm).closed)
        assertTrue(state(vm).accessLost)
        assertNull(state(vm).error)
    }

    // ---------- משימה 59: טיפול באובדן גישה ----------

    /** בעלת הרשימה מסירה את אורנאל בזמן שהרשימה פתוחה אצלה: המסך של אורנאל נסגר עם הודעה. */
    @Test
    fun aRemovedMemberLosesTheOpenList() {
        val listId = newList()
        ornealJoins(listId)
        source.signedInUid = EDITOR
        val vm = openEditor(listId)
        assertFalse(state(vm).closed)

        source.signedInUid = OWNER
        runBlocking { sharing.removeMember(listId, EDITOR).getOrThrow() }

        assertTrue(state(vm).closed)
        assertTrue(state(vm).accessLost)
    }

    /** בעלת הרשימה מוחקת אותה בזמן שהיא פתוחה אצל אורנאל: גם אז המסך של אורנאל נסגר עם הודעה. */
    @Test
    fun aListDeletedByTheOwnerClosesItForTheMember() {
        val listId = newList()
        ornealJoins(listId)
        source.signedInUid = EDITOR
        val vm = openEditor(listId)

        source.signedInUid = OWNER
        runBlocking { lists.deleteList(listId).getOrThrow() }

        assertTrue(state(vm).closed)
        assertTrue(state(vm).accessLost)
    }

    /** כשבעלת הרשימה מוחקת אותה בעצמה, המסך נסגר בלי הודעת "איבדת גישה". */
    @Test
    fun deletingMyOwnListShowsNoAccessLostMessage() {
        val vm = openEditor(newList())

        vm.deleteList()

        assertTrue(state(vm).closed)
        assertFalse(state(vm).accessLost)
    }

    /**
     * ב-Firebase, אחרי ההסרה כללי האבטחה חוסמים את ההאזנה, והשגיאה מגיעה כ-NOT_MEMBER.
     * כאן מקור נתונים שמחקה את זה: ההאזנה לרשימה נכשלת מיד. המסך נסגר עם הודעה.
     */
    @Test
    fun aBlockedListenerClosesTheScreen() {
        val listId = newList()
        val blocked = object : com.smartcart.app.data.source.DataSource by source {
            override fun observeList(listId: String) =
                kotlinx.coroutines.flow.flow<com.smartcart.app.data.model.ShoppingList?> {
                    throw com.smartcart.app.data.AppException(ErrorCode.NOT_MEMBER)
                }
        }
        val vm = ListEditorViewModel(ListRepository(blocked), ItemRepository(blocked), SharingRepository(blocked))
        vm.load(listId)

        assertTrue(state(vm).closed)
        assertTrue(state(vm).accessLost)
    }

    /** שגיאה אחרת (כאן: רשת) לא סוגרת את המסך: היא מוצגת ונעלמת אחרי שהמסך הציג אותה. */
    @Test
    fun aNetworkErrorKeepsTheScreenOpen() {
        val listId = newList()
        val offline = object : com.smartcart.app.data.source.DataSource by source {
            override fun observeItems(listId: String) =
                kotlinx.coroutines.flow.flow<List<com.smartcart.app.data.model.ListItem>> {
                    throw java.io.IOException("no network")
                }
        }
        val vm = ListEditorViewModel(ListRepository(offline), ItemRepository(offline), SharingRepository(offline))
        vm.load(listId)

        assertFalse(state(vm).closed)
        assertEquals(ErrorCode.NETWORK_ERROR, state(vm).error)
        vm.onErrorShown()
        assertNull(state(vm).error)
    }

    /** המזהים של שתי המשתמשות בבדיקות: יסכה (בעלת הרשימה) ואורנאל (משתתפת). */
    private companion object {
        const val OWNER = "yiska"
        const val EDITOR = "orneal"
    }
}
