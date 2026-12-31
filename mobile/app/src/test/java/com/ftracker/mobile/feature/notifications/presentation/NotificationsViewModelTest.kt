package com.ftracker.mobile.feature.notifications.presentation

import com.ftracker.mobile.R
import com.ftracker.mobile.feature.accounts.domain.AccountRepository
import com.ftracker.mobile.feature.rules.domain.InMemoryMerchantRuleStore
import com.ftracker.mobile.feature.transactions.domain.CategoryUsageRanking
import com.ftracker.mobile.feature.transactions.domain.CategoryUsageSource
import com.ftracker.mobile.feature.transactions.domain.InMemoryCategoryStore
import com.ftracker.mobile.feature.transactions.domain.LedgerCategory
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import java.lang.reflect.Proxy
import kotlin.coroutines.Continuation
import kotlin.coroutines.intrinsics.COROUTINE_SUSPENDED
import kotlin.coroutines.resume
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class NotificationsViewModelTest {
    private val approved: MutableList<String> = mutableListOf()
    private val rejected: MutableList<String> = mutableListOf()
    private val unrejected: MutableList<String> = mutableListOf()
    private val needingLimit: MutableSet<String> = mutableSetOf()
    private val usageSince: MutableList<Long> = mutableListOf()
    private val categoryStore: InMemoryCategoryStore = InMemoryCategoryStore()
    private var nowMs: Long = 1_000L
    private var limitResult: Boolean = true
    private var holdSetCreditLimit: Boolean = false
    private var pendingLimitSave: Continuation<Any?>? = null
    private lateinit var viewModel: NotificationsViewModel

    // Proxy keeps the fakes to the few calls the VM makes; suspend methods return plain values.
    private val repository: TransactionInboxRepository = Proxy.newProxyInstance(
        javaClass.classLoader,
        arrayOf(TransactionInboxRepository::class.java)
    ) { _, method, args ->
        when (method.name) {
            "observeInbox", "observePendingInbox" -> flowOf(emptyList<Any>())
            "creditCardNeedingLimit" -> if (args[0] in needingLimit) "acct" else null
            "setCreditLimit" -> when {
                holdSetCreditLimit -> {
                    @Suppress("UNCHECKED_CAST")
                    pendingLimitSave = args.last() as Continuation<Any?>
                    COROUTINE_SUSPENDED
                }
                else -> limitResult.also { if (it) needingLimit.clear() }
            }
            "approve" -> true.also { approved.add(args[0] as String) }
            "reject" -> true.also { rejected.add(args[0] as String) }
            "unreject" -> true.also { unrejected.add(args[0] as String) }
            else -> null
        }
    } as TransactionInboxRepository

    private val accounts: AccountRepository = Proxy.newProxyInstance(
        javaClass.classLoader,
        arrayOf(AccountRepository::class.java)
    ) { _, method, _ ->
        when (method.name) {
            "observeAccounts" -> flowOf(emptyList<Any>())
            "listActiveAccounts" -> emptyList<Any>()
            else -> null
        }
    } as AccountRepository

    @BeforeTest
    fun setUp(): Unit {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        viewModel = NotificationsViewModel(
            repository = repository,
            accountRepository = accounts,
            categoryStore = categoryStore,
            categoryUsageSource = CategoryUsageSource { since: Long -> usageSince.add(since).let { emptyList() } },
            merchantRuleStore = InMemoryMerchantRuleStore(),
            initialIsCompactView = false,
            persistCompactView = {},
            readString = { _: Int, _: List<Any> -> "text" },
            readListenerStatus = { NotificationsViewModel.ListenerStatus(false, false) },
            openOutput = { null },
            nowEpochMs = { nowMs }
        )
    }

    @AfterTest
    fun tearDown(): Unit {
        Dispatchers.resetMain()
    }

    private fun bulkNeedingLimitThen(cancel: Boolean): Unit {
        needingLimit.add("a")
        viewModel.onEvent(NotificationsEvent.ApproveMany(listOf("a", "b")))
        if (cancel) {
            viewModel.onEvent(NotificationsEvent.CancelCreditLimit)
        }
        needingLimit.add("c")
        viewModel.onEvent(NotificationsEvent.Approve("c", null))
        viewModel.onEvent(NotificationsEvent.SaveLimitAndApprove("acct", 100_000L, "c", null))
    }

    @Test
    fun cancelledBulkApproveDoesNotLeakIntoNextSingleApprove(): Unit {
        bulkNeedingLimitThen(cancel = true)
        assertEquals(listOf("c"), approved)
    }

    @Test
    fun singleApproveDropsStaleBulkIdsWithoutCancel(): Unit {
        bulkNeedingLimitThen(cancel = false)
        assertEquals(listOf("c"), approved)
    }

    @Test
    fun usageSnapshotUsesInjectedClockForNinetyDayWindow(): Unit {
        nowMs = CategoryUsageRanking.WINDOW_MS + 5L
        viewModel.onEvent(NotificationsEvent.SnapshotCategoryUsage)
        assertEquals(listOf(5L), usageSince)
    }

    @Test
    fun rejectManyCanUndoEverySelectedCandidate(): Unit {
        viewModel.onEvent(NotificationsEvent.RejectMany(listOf("a", "b")))
        viewModel.onEvent(NotificationsEvent.Undo(InboxUndo.RejectMany(listOf("a", "b"))))

        assertEquals(listOf("a", "b"), rejected)
        assertEquals(listOf("a", "b"), unrejected)
    }

    @Test
    fun cancelWhileLimitSaveInFlightKeepsDeferredBulkIds(): Unit {
        needingLimit.add("a")
        viewModel.onEvent(NotificationsEvent.ApproveMany(listOf("a", "b")))
        holdSetCreditLimit = true
        viewModel.onEvent(NotificationsEvent.SaveLimitAndApprove("acct", 100_000L, "a", null))
        viewModel.onEvent(NotificationsEvent.CancelCreditLimit)
        holdSetCreditLimit = false
        needingLimit.clear()
        checkNotNull(pendingLimitSave).resume(true)
        assertEquals(listOf("a", "b"), approved)
    }

    @Test
    fun cancelAfterFailedLimitSaveStillDropsDeferredBulkIds(): Unit {
        needingLimit.add("a")
        viewModel.onEvent(NotificationsEvent.ApproveMany(listOf("a", "b")))
        limitResult = false
        viewModel.onEvent(NotificationsEvent.SaveLimitAndApprove("acct", 100_000L, "a", null))
        viewModel.onEvent(NotificationsEvent.CancelCreditLimit)
        limitResult = true
        viewModel.onEvent(NotificationsEvent.SaveLimitAndApprove("acct", 100_000L, "a", null))
        assertEquals(listOf("a"), approved)
    }

    @Test
    fun createCategoryWithExistingCustomLabelAppliesNewEmojiPick(): Unit {
        kotlinx.coroutines.test.runTest { categoryStore.create("Gym", null, 1L) }
        viewModel.onEvent(NotificationsEvent.CreateCategory("gym", "🏋️", isEmojiPicked = true))
        assertEquals("🏋️", emojiOf("gym"))
        viewModel.onEvent(NotificationsEvent.CreateCategory("Gym", "🎯", isEmojiPicked = true))
        assertEquals("🎯", emojiOf("gym"))
    }

    @Test
    fun createCategoryWithExistingCustomLabelIgnoresUnpickedSuggestion(): Unit {
        kotlinx.coroutines.test.runTest { categoryStore.create("Gym", "🎯", 1L) }
        viewModel.onEvent(NotificationsEvent.CreateCategory("Gym", "🏋️", isEmojiPicked = false))
        assertEquals("🎯", emojiOf("gym"))
    }

    @Test
    fun createCategoryWithExistingLabelAndUnpickedEmojiDoesNotAddDuplicate(): Unit {
        kotlinx.coroutines.test.runTest { categoryStore.create("Gym", "🎯", 1L) }
        viewModel.onEvent(NotificationsEvent.CreateCategory("Gym", "🏋️", isEmojiPicked = false))
        assertEquals(1, viewModel.uiState.value.categories.count { category -> category.label == "Gym" })
    }

    @Test
    fun createCategoryWithExistingCustomLabelAndBlankEmojiKeepsEmoji(): Unit {
        kotlinx.coroutines.test.runTest { categoryStore.create("Gym", "🏋️", 1L) }
        viewModel.onEvent(NotificationsEvent.CreateCategory("Gym", "  ", isEmojiPicked = true))
        viewModel.onEvent(NotificationsEvent.CreateCategory("Gym", null, isEmojiPicked = true))
        assertEquals("🏋️", emojiOf("gym"))
    }

    @Test
    fun createCategoryWithExistingLabelAndInvalidEmojiShowsMessage(): Unit = kotlinx.coroutines.test.runTest {
        categoryStore.create("Gym", "🏋️", 1L)
        val effects: MutableList<NotificationsEffect> = mutableListOf()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.effects.collect { effect: NotificationsEffect -> effects.add(effect) }
        }
        viewModel.onEvent(NotificationsEvent.CreateCategory("Gym", "ab", isEmojiPicked = true))
        assertEquals("🏋️", emojiOf("gym"))
        assertEquals(listOf<NotificationsEffect>(NotificationsEffect.ShowMessage(R.string.inbox_category_emoji_invalid)), effects)
    }

    @Test
    fun createCategoryWithBuiltInLabelLeavesEmojiAlone(): Unit {
        kotlinx.coroutines.test.runTest {
            categoryStore.replaceAll(listOf(LedgerCategory("dining", "Dining", 0, true, 1L)))
        }
        viewModel.onEvent(NotificationsEvent.CreateCategory("Dining", "🍕", isEmojiPicked = true))
        assertEquals(null, emojiOf("dining"))
    }

    private fun emojiOf(id: String): String? =
        viewModel.uiState.value.categories.first { category -> category.id == id }.emoji
}
