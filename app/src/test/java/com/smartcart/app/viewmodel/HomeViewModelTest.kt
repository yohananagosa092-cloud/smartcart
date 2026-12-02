package com.smartcart.app.viewmodel

import androidx.arch.core.executor.testing.InstantTaskExecutorRule
import com.smartcart.app.data.model.ComparisonMode
import com.smartcart.app.data.repository.ComparisonRepository
import com.smartcart.app.data.repository.ItemRepository
import com.smartcart.app.data.repository.ListRepository
import com.smartcart.app.data.repository.ProductRepository
import com.smartcart.app.data.repository.SharingRepository
import com.smartcart.app.data.repository.UserRepository
import com.smartcart.app.data.source.FakeDataSource
import com.smartcart.app.viewmodel.lists.HomeViewModel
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
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** בדיקות ל-ViewModel של מסך 06 · מסך הבית (משימה 27): המונים, הרשימה האחרונה וראשי התיבות. */
@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {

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
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher()) // viewModelScope רץ מיד בבדיקה

    /** אחרי כל בדיקה: מחזירים את ה-Dispatcher הרגיל, כדי שבדיקה אחת לא תשפיע על הבאה. */
    @After
    fun tearDown() = Dispatchers.resetMain()

    /** המצב הנוכחי של המסך. ה-!! אומר "אני בטוחה שיש ערך" (תמיד יש מצב התחלתי). */
    private fun state(vm: HomeViewModel) = vm.state.value!!

    /** יוצרת ViewModel של מסך הבית וטוענת את הנתונים, כמו כשהמסך נפתח. */
    private fun loadedViewModel() = HomeViewModel(lists, users).apply { load() }

    /** מחברת משתמשת ויוצרת לה פרופיל. */
    private fun signIn(uid: String, name: String) = runBlocking {
        source.signedInUid = uid
        users.createProfile(name, "$uid@test.com").getOrThrow()
    }

    /** יוצרת רשימה. ההמתנה הקצרה מבטיחה שלכל רשימה זמן עדכון אחר, כך שהמיון לפי זמן קבוע. */
    private fun createList(name: String): String = runBlocking {
        Thread.sleep(5)
        lists.createList(name).getOrThrow().id
    }

    /** משתמשת אחרת מצטרפת לרשימה דרך קישור ההזמנה, ואז המשתמשת הראשונה מתחברת חזרה. */
    private fun joinAs(otherUid: String, listId: String, backTo: String) = runBlocking {
        val link = sharing.createInviteLink(listId).getOrThrow()
        signIn(otherUid, "אורנאל דהן")
        sharing.joinList(link.substringAfterLast('/')).getOrThrow()
        source.signedInUid = backTo
    }

    /** משתמשת חדשה בלי רשימות: כל המונים 0, ואין "רשימה אחרונה". */
    @Test
    fun withoutListsAllCountersAreZero() {
        signIn("yiska", "יסכה נגוסה")

        val vm = loadedViewModel()

        assertEquals(0, state(vm).createdCount)
        assertEquals(0, state(vm).sharedCount)
        assertEquals(0, state(vm).privateCount)
        assertNull(state(vm).latestList)
        assertFalse(state(vm).loading)
    }

    /** הברכה "שלום ..." וראשי התיבות בתמונת הפרופיל לקוחים מהשם בפרופיל ("יסכה נגוסה" ← "ינ"). */
    @Test
    fun greetingAndInitialsComeFromTheProfile() {
        signIn("yiska", "יסכה נגוסה")

        val vm = loadedViewModel()

        assertEquals("יסכה נגוסה", state(vm).displayName)
        assertEquals("ינ", state(vm).initials)
    }

    /** שלוש רשימות, ובאחת מהן הצטרפה משתתפת: שיצרתי 3, שיתפתי 1, פרטיות 2. תמיד שיצרתי = שיתפתי + פרטיות. */
    @Test
    fun createdEqualsSharedPlusPrivate() {
        signIn("yiska", "יסכה נגוסה")
        val weekly = createList("קנייה שבועית")
        createList("פסח")
        createList("שבת")
        joinAs("orneal", weekly, backTo = "yiska")

        val vm = loadedViewModel()

        assertEquals(3, state(vm).createdCount)
        assertEquals(1, state(vm).sharedCount)
        assertEquals(2, state(vm).privateCount)
    }

    /** רשימה שמישהי אחרת יצרה ושיתפה איתי לא נספרת במונים של מסך הבית (היא מוצגת במסך 17). */
    @Test
    fun aListSomeoneElseSharedWithMeIsNotCounted() {
        signIn("orneal", "אורנאל דהן")
        val hers = createList("של אורנאל")
        val link = runBlocking { sharing.createInviteLink(hers).getOrThrow() }
        signIn("yiska", "יסכה נגוסה")
        runBlocking { sharing.joinList(link.substringAfterLast('/')).getOrThrow() }

        val vm = loadedViewModel()

        // רשימות ששותפו איתה מוצגות במסך 17, לא במונים של מסך הבית
        assertEquals(0, state(vm).createdCount)
        assertNull(state(vm).latestList)
    }

    /** "הרשימה האחרונה" היא זו שעודכנה אחרונה, ומוצגת איתה הרשת הזולה והסכום מההשוואה האחרונה. */
    @Test
    fun theLatestListIsTheLastUpdatedWithItsLastComparison() {
        signIn("yiska", "יסכה נגוסה")
        createList("ישנה")
        val weekly = createList("קנייה שבועית")
        runBlocking {
            Thread.sleep(5)
            items.addProduct(weekly, products.search("חלב").getOrThrow().first()).getOrThrow()
            comparisons.startComparison(weekly, ComparisonMode.LIST).getOrThrow()
        }

        val vm = loadedViewModel()

        val latest = state(vm).latestList
        assertNotNull(latest)
        assertEquals(weekly, latest!!.id)
        assertEquals("קנייה שבועית", latest.name)
        assertNotNull(latest.cheapestChain)
        assertNotNull(latest.cheapestTotal)
    }

    /** רשימה שעוד לא הושוותה מוצגת בלי רשת ובלי סכום. */
    @Test
    fun aListThatWasNotComparedHasNoChainOrTotal() {
        signIn("yiska", "יסכה נגוסה")
        createList("חדשה")

        val vm = loadedViewModel()

        assertEquals("חדשה", state(vm).latestList!!.name)
        assertNull(state(vm).latestList!!.cheapestChain)
        assertNull(state(vm).latestList!!.cheapestTotal)
    }

    /** ראשי תיבות: אות ראשונה של השם הפרטי ושל שם המשפחה. שם של מילה אחת: אות אחת. רווחים מיותרים לא מפריעים. */
    @Test
    fun initialsUseTheFirstLetterOfTheFirstTwoWords() {
        assertEquals("ינ", initialsOf("יסכה נגוסה"))
        assertEquals("א", initialsOf("אורנאל"))
        assertEquals("הא", initialsOf("  הודיה   אזולאי כהן "))
        assertEquals("", initialsOf(""))
    }
}
