package com.ftracker.mobile.feature.notifications.presentation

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
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import java.lang.reflect.Proxy
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class NotificationsViewModelTest {
    private val approved: MutableList<String> = mutableListOf()
    private val needingLimit: MutableSet<String> = mutableSetOf()
    private val usageSince: MutableList<Long> = mutableListOf()
    private val categoryStore: InMemoryCategoryStore = InMemoryCategoryStore()
    private var nowMs: Long = 1_000L
    private lateinit var viewModel: NotificationsViewModel

    // Proxy keeps the fakes to the few calls the VM makes; suspend methods return plain values.
    private val repository: TransactionInboxRepository = Proxy.newProxyInstance(
        javaClass.classLoader,
        arrayOf(TransactionInboxRepository::class.java)
    ) { _, method, args ->
        when (method.name) {
            "observeInbox" -> flowOf(emptyList<Any>())
            "creditCardNeedingLimit" -> if (args[0] in needingLimit) "acct" else null
            "setCreditLimit" -> true.also { needingLimit.clear() }
            "approve" -> true.also { approved.add(args[0] as String) }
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
    fun createCategoryWithExistingCustomLabelAppliesEmojiOnce(): Unit {
        kotlinx.coroutines.test.runTest { categoryStore.create("Gym", null, 1L) }
        viewModel.onEvent(NotificationsEvent.CreateCategory("gym", "🏋️"))
        assertEquals("🏋️", emojiOf("gym"))
        viewModel.onEvent(NotificationsEvent.CreateCategory("Gym", "🎯"))
        assertEquals("🏋️", emojiOf("gym"))
    }

    @Test
    fun createCategoryWithBuiltInLabelLeavesEmojiAlone(): Unit {
        kotlinx.coroutines.test.runTest {
            categoryStore.replaceAll(listOf(LedgerCategory("dining", "Dining", 0, true, 1L)))
        }
        viewModel.onEvent(NotificationsEvent.CreateCategory("Dining", "🍕"))
        assertEquals(null, emojiOf("dining"))
    }

    private fun emojiOf(id: String): String? =
        viewModel.uiState.value.categories.first { category -> category.id == id }.emoji
}
