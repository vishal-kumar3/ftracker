package com.ftracker.mobile.feature.transactions.presentation

import android.app.Application
import android.os.Bundle
import android.view.LayoutInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.fragment.findNavController
import com.ftracker.mobile.FtrackerApplication
import com.ftracker.mobile.R
import com.ftracker.mobile.core.ui.HapticFeedbacks
import com.ftracker.mobile.core.ui.MoneyFormats
import com.ftracker.mobile.core.ui.components.CategoryVisuals
import com.ftracker.mobile.core.ui.showAnchoredSnackbar
import com.ftracker.mobile.databinding.FragmentCategoriesBinding
import com.ftracker.mobile.databinding.ItemCategoryManageBinding
import com.ftracker.mobile.feature.insights.domain.SpendPeriod
import com.ftracker.mobile.feature.insights.domain.SpendFilter
import com.ftracker.mobile.feature.pickers.presentation.CategorySheets
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import com.ftracker.mobile.feature.transactions.domain.CategoryStore
import com.ftracker.mobile.feature.transactions.domain.LedgerCategory
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

data class CategoryManagerUiState(
    val categories: List<LedgerCategory> = emptyList(),
    val monthTotalsMinor: Map<String, Long> = emptyMap(),
    val monthLabel: String = "",
    val isLoaded: Boolean = false
)

sealed interface CategoryManagerEvent {
    data class Create(val label: String, val emoji: String?) : CategoryManagerEvent
    data class Update(val id: String, val label: String, val emoji: String?) : CategoryManagerEvent
    data class Delete(val id: String) : CategoryManagerEvent
}

sealed interface CategoryManagerEffect {
    data object Saved : CategoryManagerEffect
    data object Deleted : CategoryManagerEffect
    data object Invalid : CategoryManagerEffect
}

class CategoriesViewModel(application: Application) : AndroidViewModel(application) {
    private val app: FtrackerApplication = application as FtrackerApplication
    private val categoryStore: CategoryStore = app.categoryStore
    private val mutableUiState: MutableStateFlow<CategoryManagerUiState> =
        MutableStateFlow(CategoryManagerUiState())
    val uiState: StateFlow<CategoryManagerUiState> = mutableUiState.asStateFlow()
    private val mutableEffects: MutableSharedFlow<CategoryManagerEffect> = MutableSharedFlow()
    val effects: SharedFlow<CategoryManagerEffect> = mutableEffects.asSharedFlow()
    private val nowEpochMs: Long = System.currentTimeMillis()
    private val nowDate: LocalDate = Instant.ofEpochMilli(nowEpochMs).atZone(SpendPeriod.IST).toLocalDate()
    private val monthStartEpochMs: Long = nowDate.withDayOfMonth(1).atStartOfDay(SpendPeriod.IST).toInstant().toEpochMilli()
    private val monthEndEpochMs: Long = nowDate.withDayOfMonth(1).plusMonths(1).atStartOfDay(SpendPeriod.IST).toInstant().toEpochMilli()
    private val monthLabel: String = nowDate.format(DateTimeFormatter.ofPattern("MMMM", Locale.getDefault()))
    init {
        viewModelScope.launch {
            combine(
                categoryStore.observeCategories(),
                app.pickerOptionsRepository.observeTransactionsForPeriod(monthStartEpochMs, monthEndEpochMs)
            ) { categories, transactions ->
                val totals: MutableMap<String, Long> = mutableMapOf()
                for (row: TransactionEntity in transactions) {
                    val categoryId: String = row.categoryId ?: continue
                    val contributionMinor: Long = SpendFilter.contributionMinor(row)
                    if (contributionMinor != 0L) {
                        totals[categoryId] = (totals[categoryId] ?: 0L) + contributionMinor
                    }
                }
                CategoryManagerUiState(
                    categories = categories,
                    monthTotalsMinor = totals,
                    monthLabel = monthLabel,
                    isLoaded = true
                )
            }.collect { state -> mutableUiState.value = state }
        }
    }
    fun onEvent(event: CategoryManagerEvent): Unit {
        when (event) {
            is CategoryManagerEvent.Create -> viewModelScope.launch {
                runCatching { categoryStore.create(event.label, event.emoji, System.currentTimeMillis()) }
                    .onSuccess { mutableEffects.emit(CategoryManagerEffect.Saved) }
                    .onFailure { mutableEffects.emit(CategoryManagerEffect.Invalid) }
            }
            is CategoryManagerEvent.Update -> viewModelScope.launch {
                runCatching { categoryStore.update(event.id, event.label, event.emoji, System.currentTimeMillis()) }
                    .onSuccess { mutableEffects.emit(CategoryManagerEffect.Saved) }
                    .onFailure { mutableEffects.emit(CategoryManagerEffect.Invalid) }
            }
            is CategoryManagerEvent.Delete -> viewModelScope.launch {
                val category: LedgerCategory? = categoryStore.listCategories().firstOrNull { row -> row.id == event.id }
                if (category?.isBuiltIn != false) return@launch
                if (categoryStore.delete(event.id)) {
                    mutableEffects.emit(CategoryManagerEffect.Deleted)
                }
            }
        }
    }
}

class CategoriesFragment : Fragment() {
    private var binding: FragmentCategoriesBinding? = null
    private val viewModel: CategoriesViewModel by viewModels()
    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        binding = FragmentCategoriesBinding.inflate(inflater, container, false)
        return binding!!.root
    }
    override fun onViewCreated(view: View, savedInstanceState: Bundle?): Unit {
        super.onViewCreated(view, savedInstanceState)
        val viewBinding: FragmentCategoriesBinding = binding!!
        viewBinding.categoriesToolbar.setNavigationOnClickListener { findNavController().popBackStack() }
        val addItem: MenuItem = viewBinding.categoriesToolbar.menu.add(
            0,
            MENU_ADD_CATEGORY,
            0,
            R.string.organise_category_create
        )
        addItem.setIcon(R.drawable.ic_plus)
        addItem.setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
        addItem.contentDescription = getString(R.string.organise_category_create)
        viewBinding.categoriesToolbar.setOnMenuItemClickListener { item ->
            if (item.itemId == MENU_ADD_CATEGORY) {
                HapticFeedbacks.performClick(viewBinding.categoriesToolbar)
                openEditor(null)
                true
            } else {
                false
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { viewModel.uiState.collect { state -> render(state) } }
                launch {
                    viewModel.effects.collect { effect ->
                        when (effect) {
                            CategoryManagerEffect.Saved -> showAnchoredSnackbar(R.string.organise_category_saved)
                            CategoryManagerEffect.Deleted -> showAnchoredSnackbar(R.string.organise_category_deleted)
                            CategoryManagerEffect.Invalid -> showAnchoredSnackbar(R.string.organise_category_name_invalid)
                        }
                    }
                }
            }
        }
    }
    override fun onDestroyView(): Unit {
        binding = null
        super.onDestroyView()
    }
    private fun render(state: CategoryManagerUiState): Unit {
        val viewBinding: FragmentCategoriesBinding = binding ?: return
        val builtInCount: Int = state.categories.count { category -> category.isBuiltIn }
        val customCount: Int = state.categories.size - builtInCount
        viewBinding.categoriesCount.text = getString(R.string.organise_category_count, builtInCount, customCount)
        viewBinding.categoriesContent.removeAllViews()
        val customs: List<LedgerCategory> = state.categories.filterNot { category -> category.isBuiltIn }
        val spendCategories: List<LedgerCategory> = state.categories.filter { category ->
            category.isBuiltIn && category.id !in SYSTEM_CATEGORY_IDS
        }
        val systemCategories: List<LedgerCategory> = state.categories.filter { category ->
            category.isBuiltIn && category.id in SYSTEM_CATEGORY_IDS
        }
        if (customs.isNotEmpty()) {
            addSection(viewBinding.categoriesContent, R.string.organise_categories_yours, null, customs, state)
        }
        addSection(viewBinding.categoriesContent, R.string.organise_categories_spends, null, spendCategories, state)
        addSection(
            viewBinding.categoriesContent,
            R.string.organise_categories_system,
            R.string.organise_categories_system_help,
            systemCategories,
            state
        )
    }
    private fun addSection(
        parent: LinearLayout,
        titleResId: Int,
        subtitleResId: Int?,
        categories: List<LedgerCategory>,
        state: CategoryManagerUiState
    ): Unit {
        val header: TextView = TextView(requireContext())
        header.text = getString(titleResId)
        header.setTextAppearance(R.style.TextAppearance_Ftracker_Title_S)
        header.setTextColor(ContextCompat.getColor(requireContext(), R.color.c_text_primary))
        ViewCompat.setAccessibilityHeading(header, true)
        parent.addView(header, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        if (subtitleResId != null) {
            val subtitle: TextView = TextView(requireContext())
            subtitle.text = getString(subtitleResId)
            subtitle.setTextAppearance(R.style.TextAppearance_Ftracker_Body_S)
            subtitle.setTextColor(ContextCompat.getColor(requireContext(), R.color.c_text_secondary))
            val subtitleParams: LinearLayout.LayoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            subtitleParams.topMargin = resources.getDimensionPixelSize(R.dimen.space_4)
            parent.addView(subtitle, subtitleParams)
        }
        val group: LinearLayout = LinearLayout(requireContext())
        group.orientation = LinearLayout.VERTICAL
        group.setPadding(
            resources.getDimensionPixelSize(R.dimen.space_8),
            resources.getDimensionPixelSize(R.dimen.space_8),
            resources.getDimensionPixelSize(R.dimen.space_8),
            resources.getDimensionPixelSize(R.dimen.space_8)
        )
        group.background = ContextCompat.getDrawable(requireContext(), R.drawable.bg_component_field)
        val groupParams: LinearLayout.LayoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        groupParams.topMargin = resources.getDimensionPixelSize(R.dimen.space_8)
        groupParams.bottomMargin = resources.getDimensionPixelSize(R.dimen.space_24)
        parent.addView(group, groupParams)
        for (category: LedgerCategory in categories) {
            val row: ItemCategoryManageBinding =
                ItemCategoryManageBinding.inflate(layoutInflater, group, false)
            row.categoryManageName.text = category.label
            val totalMinor: Long = state.monthTotalsMinor[category.id] ?: 0L
            row.categoryManageSummary.text = if (totalMinor > 0L) {
                getString(
                    R.string.organise_category_month_total,
                    MoneyFormats.formatAbsolute(totalMinor, "INR"),
                    state.monthLabel
                )
            } else {
                getString(R.string.organise_category_no_spends)
            }
            CategoryVisuals.bindTile(
                row.categoryManageTile,
                row.categoryManageIcon,
                row.categoryManageEmoji,
                CategoryVisuals.forId(category.id),
                category.emoji.takeUnless { category.isBuiltIn }
            )
            row.root.contentDescription = "${category.label}, ${row.categoryManageSummary.text}"
            row.root.setOnClickListener { openEditor(category) }
            group.addView(row.root)
            if (category != categories.last()) {
                val divider: View = View(requireContext())
                divider.setBackgroundColor(ContextCompat.getColor(requireContext(), R.color.c_border_subtle))
                val dividerParams: LinearLayout.LayoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    resources.getDimensionPixelSize(R.dimen.comp_stroke)
                )
                dividerParams.topMargin = resources.getDimensionPixelSize(R.dimen.space_4)
                dividerParams.bottomMargin = resources.getDimensionPixelSize(R.dimen.space_4)
                group.addView(divider, dividerParams)
            }
        }
    }
    private fun openEditor(category: LedgerCategory?): Unit {
        CategorySheets.showManageCategoryDialog(
            fragment = this,
            category = category,
            onCreate = { label, emoji -> viewModel.onEvent(CategoryManagerEvent.Create(label, emoji)) },
            onUpdate = { id, label, emoji -> viewModel.onEvent(CategoryManagerEvent.Update(id, label, emoji)) },
            onDelete = { id -> viewModel.onEvent(CategoryManagerEvent.Delete(id)) }
        )
    }
    companion object {
        private const val MENU_ADD_CATEGORY: Int = 15015
        private val SYSTEM_CATEGORY_IDS: Set<String> = setOf("refund", "cashback", "income", "transfer", "repayment")
    }
}
