package com.smartcart.app.data

import com.smartcart.app.data.model.ChainId.CHATZI_HINAM
import com.smartcart.app.data.model.ChainId.RAMI_LEVY
import com.smartcart.app.data.model.ChainId.SHUFERSAL
import com.smartcart.app.data.model.ComparisonMode
import com.smartcart.app.data.model.Role
import com.smartcart.app.data.repository.ComparisonRepository
import com.smartcart.app.data.repository.ItemRepository
import com.smartcart.app.data.repository.ListRepository
import com.smartcart.app.data.repository.ProductRepository
import com.smartcart.app.data.repository.SharingRepository
import com.smartcart.app.data.repository.UserRepository
import com.smartcart.app.data.source.FakeDataSource
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import com.smartcart.app.data.source.requireUid
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** בדיקות לשכבת הנתונים מול מקור הנתונים המדומה. */
class DataLayerTest {

    private val source = FakeDataSource(delayMs = 0, seed = false)
    private val users = UserRepository(source)
    private val lists = ListRepository(source)
    private val items = ItemRepository(source)
    private val products = ProductRepository(source)
    private val comparisons = ComparisonRepository(source)
    private val sharing = SharingRepository(source)

    @Test
    fun myListsFiltersByNameSharingAndComparison() = runBlocking {
        val screen = com.smartcart.app.viewmodel.lists.MyListsViewModel(lists)
        val own = lists.createList("קניות").getOrThrow()
        val shared = own.copy(id = "2", name = "שבת", memberUids = own.memberUids + "second", lastComparisonId = "c")
        val rows = listOf(own, shared)
        assertEquals(listOf(own), screen.filter(rows, "", 1))
        assertEquals(listOf(shared), screen.filter(rows, " שב ", 2))
        assertEquals(listOf(shared), screen.filter(rows, "", 3))
        assertEquals(0, screen.filter(rows, "שבת", 1).size)
    }

    @Test
    fun resultsRequireMatchingListAndDoneStatus() = runBlocking {
        val vm = com.smartcart.app.viewmodel.compare.ResultsViewModel(comparisons)
        val list = lists.createList("קניות").getOrThrow()
        items.addProduct(list.id, product("חלב")).getOrThrow()
        val id = comparisons.createComparison(list.id, ComparisonMode.BUDGET, 100).getOrThrow()
        assertNull(vm.result(list.id, id))
        comparisons.runComparison(list.id, id).getOrThrow()
        assertNull(vm.result("other", id))
        assertEquals(5, vm.result(list.id, id)?.totals?.size)
    }

    private suspend fun product(query: String) = products.search(query).getOrThrow().first()

    private fun errorOf(result: Result<*>) = (result.exceptionOrNull() as AppException).code

    @Test
    fun seededDataSourceCanInitializeBeforeFirestoreIsOpened() = runBlocking {
        val seeded = FakeDataSource(delayMs = 0)
        val uid = requireNotNull(seeded.currentUid())
        assertEquals(true, seeded.getListsOwnedBy(uid).isNotEmpty())
    }

    @Test
    fun pendingInvitationIsVisibleOnlyToItsRecipientAndCanBeDeclinedOnce() = runBlocking {
        val seeded = FakeDataSource(delayMs = 0)
        val invitations = SharingRepository(seeded)
        val recipient = seeded.signedInUid
        val invitation = invitations.pendingInvitations().getOrThrow().single()
        seeded.signedInUid = "other_user"
        assertEquals(emptyList<Any>(), invitations.pendingInvitations().getOrThrow())
        assertEquals(ErrorCode.LINK_NOT_FOUND, errorOf(invitations.respondToPendingInvitation(invitation.token, true)))
        seeded.signedInUid = recipient
        assertNull(invitations.respondToPendingInvitation(invitation.token, false).getOrThrow())
        assertEquals(emptyList<Any>(), invitations.pendingInvitations().getOrThrow())
        assertEquals(ErrorCode.LINK_NOT_FOUND, errorOf(invitations.respondToPendingInvitation(invitation.token, false)))
    }

    @Test
    fun ownedListsExcludeOtherAccountsAndRejectSignedOutReads() = runBlocking {
        val screen = com.smartcart.app.viewmodel.lists.MyListsViewModel(lists)
        val mine = lists.createList("קניות").getOrThrow()
        val owner = source.signedInUid
        source.signedInUid = "another_account"
        lists.createList("פרטי").getOrThrow()
        source.signedInUid = owner
        assertEquals(listOf(mine.id), screen.load().getOrThrow().map { it.id })
        source.signedInUid = null
        assertEquals(ErrorCode.NOT_SIGNED_IN, errorOf(screen.load()))
    }

    @Test
    fun freeItemIsSavedWithoutABarcodeAndCannotStartAComparison() = runBlocking {
        val list = lists.createList("קניות").getOrThrow()
        val free = items.addFreeItem(list.id, "  פטרוזיליה  ").getOrThrow()
        assertEquals("פטרוזיליה", free.name)
        assertEquals("", free.barcode)
        assertEquals(1, free.quantity)
        assertEquals(listOf(free.id), items.items(list.id).getOrThrow().map { it.id })
        assertEquals(ErrorCode.LIST_EMPTY, errorOf(comparisons.startComparison(list.id, ComparisonMode.LIST)))
    }

    @Test
    fun addingTheSameProductTwiceIncreasesTheQuantity() = runBlocking {
        val list = lists.createList("קניות").getOrThrow()
        val milk = product("חלב")

        items.addProduct(list.id, milk).getOrThrow()
        items.addProduct(list.id, milk).getOrThrow()

        val saved = items.items(list.id).getOrThrow()
        assertEquals(1, saved.size)
        assertEquals(2, saved.first().quantity)
        assertEquals(1, lists.getList(list.id).getOrThrow()!!.itemCount)
    }

    /**
     * החיפוש מפרק מילים כמו השרת (כל תו שאינו אות או ספרה מפריד),
     * כך ש-"3% חלב" מוצא את "חלב 3% שומן" גם כשהמילים בסדר אחר ועם סימנים.
     */
    @Test
    fun searchSplitsWordsLikeTheServer() = runBlocking {
        assertEquals(listOf("קוקה", "קולה", "1", "5"), ProductRepository.wordsOf("קוקה-קולה 1.5"))
        assertEquals("חלב 3% שומן", products.search("3% חלב").getOrThrow().first().name)
        assertEquals(emptyList<Any>(), products.search("3%").getOrThrow()) // אין מילה של 2 תווים לפחות
    }

    /**
     * נתוני הדמה עם רשימה לדוגמה (כמו באפליקציה) נוצרים בלי לקרוס.
     * הבאג: מונה השינויים הוגדר אחרי ה-init, ולכן היה ריק כש-seedDemo השתמש בו.
     */
    @Test
    fun theDemoDataSourceStartsWithItsSampleList() = runBlocking {
        val demo = FakeDataSource(delayMs = 0, seed = true)
        assertTrue(demo.getListsForMember(demo.requireUid()).isNotEmpty())
    }

    @Test
    fun editingAStaleRowKeepsTheOtherFieldAndRespectsListOwnership() = runBlocking {
        val list = lists.createList("קניות").getOrThrow()
        val original = items.addProduct(list.id, product("חלב")).getOrThrow()
        assertEquals(true, lists.isOwner(list))

        items.changeQuantity(list.id, original, 3).getOrThrow()
        items.changeNote(list.id, original, "ללא לקטוז").getOrThrow()
        val saved = items.items(list.id).getOrThrow().single()
        assertEquals(3, saved.quantity)
        assertEquals("ללא לקטוז", saved.note)

        lists.renameList(list.id, "סוף שבוע").getOrThrow()
        assertEquals("סוף שבוע", lists.getList(list.id).getOrThrow()?.name)
        items.removeItem(list.id, saved.id).getOrThrow()
        assertEquals(0, lists.getList(list.id).getOrThrow()?.itemCount)
        assertEquals(true, lists.deleteList(list.id).getOrThrow())
        assertNull(lists.getList(list.id).getOrThrow())
    }

    @Test
    fun quantityOutsideTheRangeIsRejected() = runBlocking {
        val list = lists.createList("קניות").getOrThrow()
        val item = items.addProduct(list.id, product("חלב")).getOrThrow()

        assertEquals(ErrorCode.INVALID_QUANTITY, errorOf(items.changeQuantity(list.id, item, 0)))
        assertEquals(ErrorCode.INVALID_QUANTITY, errorOf(items.changeQuantity(list.id, item, 1000)))
    }

    @Test
    fun budgetComparisonCountsOnlyItemsFoundInAllChains() = runBlocking {
        val list = lists.createList("קניות").getOrThrow()
        val milk = product("חלב")
        items.addProduct(list.id, milk).getOrThrow()
        items.addProduct(list.id, milk).getOrThrow()
        items.addProduct(list.id, product("לחם")).getOrThrow()
        items.addProduct(list.id, product("ביצים")).getOrThrow()
        items.addProduct(list.id, product("קפה")).getOrThrow() // חסר ביוחננוף

        val id = comparisons.startComparison(list.id, ComparisonMode.BUDGET, budget = 32).getOrThrow()
        val result = comparisons.comparison(id).getOrThrow()!!.result!!

        assertEquals(3, result.commonItems)
        assertEquals("קפה נמס", result.missingItems.single().name)
        // רמי לוי: 2 × 6.20 + 7.30 + 11.90 = 31.60
        assertEquals(31.60, result.totals.getValue(RAMI_LEVY), 0.001)
        // שופרסל: 2 × 6.90 + 7.30 + 13.50 = 34.60
        assertEquals(34.60, result.totals.getValue(SHUFERSAL), 0.001)
        assertEquals(RAMI_LEVY, result.cheapestChain)
        assertEquals(0.40, result.budgetLeft!!.getValue(RAMI_LEVY), 0.001)
        assertEquals(-0.10, result.budgetLeft!!.getValue(CHATZI_HINAM), 0.001)
        assertEquals(31.60, lists.getList(list.id).getOrThrow()!!.lastCheapestTotal!!, 0.001)
    }

    @Test
    fun emptyListCannotBeCompared() = runBlocking {
        val list = lists.createList("ריקה").getOrThrow()

        assertEquals(ErrorCode.LIST_EMPTY, errorOf(comparisons.startComparison(list.id, ComparisonMode.LIST)))
    }

    @Test
    fun joiningThroughTheLinkAddsAnEditorOnce() = runBlocking {
        users.createProfile("בעלת הרשימה", "Owner@Test.com").getOrThrow()
        val list = lists.createList("משותפת").getOrThrow()
        val token = sharing.createInviteLink(list.id).getOrThrow().substringAfterLast("/")

        source.signedInUid = "friend"
        users.createProfile("חברה", "friend@test.com").getOrThrow()

        assertEquals(list.id, sharing.joinList(token).getOrThrow())
        assertEquals(ErrorCode.ALREADY_MEMBER, errorOf(sharing.joinList(token)))
        assertEquals(listOf(Role.OWNER, Role.EDITOR), sharing.members(list.id).getOrThrow().map { it.role })
    }

    /** אינטגרציה 1: ensureProfile יוצרת פרופיל רק בפעם הראשונה, ולא דורסת שם שהמשתמשת שינתה. */
    @Test
    fun ensureProfileCreatesOnlyOnce() = runBlocking {
        val first = users.ensureProfile("דנה", "Dana@Test.com").getOrThrow()
        assertEquals("dana@test.com", first.email)

        users.updateDisplayName("דנה כהן").getOrThrow()
        // התחברות נוספת: הפרופיל כבר קיים, אז הוא חוזר כמו שהוא ולא נוצר מחדש
        assertEquals("דנה כהן", users.ensureProfile("דנה", "dana@test.com").getOrThrow().displayName)
    }

    @Test
    fun listenersReceiveEveryChange() = runBlocking {
        val list = lists.createList("קניות").getOrThrow()
        val milk = product("חלב")

        withTimeout(5_000) {
            // מתחילים להאזין לפריטים, כמו מסך 08
            val updates = async(start = CoroutineStart.UNDISPATCHED) {
                items.observeItems(list.id).take(3).toList()
            }
            items.addProduct(list.id, milk).getOrThrow() // עדכון ראשון: חלב, כמות 1
            yield()
            items.addProduct(list.id, milk).getOrThrow() // עדכון שני: חלב, כמות 2
            yield()

            val seen = updates.await()
            assertEquals(listOf(0, 1, 1), seen.map { it.size }) // רשימה ריקה, ואז פריט אחד
            assertEquals(listOf(1, 2), seen.drop(1).map { it.single().quantity })
        }
    }

    @Test
    fun cancelledLinkCannotBeUsed() = runBlocking {
        val list = lists.createList("משותפת").getOrThrow()
        val token = sharing.createInviteLink(list.id).getOrThrow().substringAfterLast("/")
        sharing.cancelInviteLink(list.id).getOrThrow()

        source.signedInUid = "friend"
        assertEquals(ErrorCode.LINK_CANCELLED, errorOf(sharing.joinList(token)))
    }

    // ---------- משימה 56: שכבת הנתונים לשיתוף ----------

    /** יוצרת פרופיל למשתמשת ומחברת אותה, כדי שהשם שלה יופיע בפרטי הקישור. */
    private suspend fun signInAs(uid: String, name: String) {
        source.signedInUid = uid
        users.createProfile(name, "$uid@test.com").getOrThrow()
    }

    /** "שיתפו איתי" מציג רק רשימות של אחרות שהצטרפתי אליהן, לא את הרשימות שלי ולא רשימות זרות. */
    @Test
    fun sharedListsShowOnlyListsOthersSharedWithMe() = runBlocking {
        signInAs("orneal", "אורנאל")
        val shared = lists.createList("קניות לשבת").getOrThrow()
        lists.createList("רשימה שלא שותפה").getOrThrow()
        val token = sharing.createInviteLink(shared.id).getOrThrow().substringAfterLast('/')

        signInAs("yiska", "יסכה")
        val mine = lists.createList("הרשימה שלי").getOrThrow()
        assertEquals(emptyList<Any>(), lists.sharedLists().getOrThrow())

        sharing.joinList(token).getOrThrow()
        assertEquals(listOf(shared.id), lists.sharedLists().getOrThrow().map { it.id })
        // "הרשימות שלי" עדיין מציג את שתיהן: את שלי ואת המשותפת
        assertEquals(setOf(mine.id, shared.id), lists.myLists().getOrThrow().map { it.id }.toSet())
    }

    /** בלי משתמשת מחוברת אי אפשר לקרוא את הרשימות המשותפות. */
    @Test
    fun sharedListsRequireASignedInUser() = runBlocking {
        source.signedInUid = null
        assertEquals(ErrorCode.NOT_SIGNED_IN, errorOf(lists.sharedLists()))
    }

    /** פרטי הרשימה נקראים ממסמך הקישור לפני ההצטרפות: שם, בעלת הרשימה, מספר הפריטים והמשתתפות. */
    @Test
    fun inviteLinkShowsTheListDetailsBeforeJoining() = runBlocking {
        signInAs("orneal", "אורנאל")
        val list = lists.createList("קניות לשבת").getOrThrow()
        items.addProduct(list.id, product("חלב")).getOrThrow()
        val token = sharing.createInviteLink(list.id).getOrThrow().substringAfterLast('/')

        signInAs("yiska", "יסכה")
        val link = sharing.inviteLink(token).getOrThrow()!!
        assertEquals(list.id, link.listId)
        assertEquals("קניות לשבת", link.listName)
        assertEquals("אורנאל", link.ownerName)
        assertEquals(1, link.itemCount)
        assertEquals(listOf("אורנאל"), link.memberNames)
        assertTrue(link.active)
    }

    /** קישור שלא קיים מחזיר null, וקישור שבוטל מסומן כלא פעיל, ולא ניתן להצטרף דרכו. */
    @Test
    fun missingOrCancelledInviteLinkCannotBeUsed() = runBlocking {
        signInAs("orneal", "אורנאל")
        val list = lists.createList("קניות לשבת").getOrThrow()
        val token = sharing.createInviteLink(list.id).getOrThrow().substringAfterLast('/')
        sharing.cancelInviteLink(list.id).getOrThrow()

        signInAs("yiska", "יסכה")
        assertNull(sharing.inviteLink("no-such-token").getOrThrow())
        assertEquals(false, sharing.inviteLink(token).getOrThrow()!!.active)
        assertEquals(ErrorCode.LINK_CANCELLED, errorOf(sharing.joinList(token)))
        assertEquals(emptyList<Any>(), lists.sharedLists().getOrThrow())
    }
}
