package com.ftracker.mobile.feature.notifications.presentation

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.GridLayout
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import com.ftracker.mobile.R
import com.ftracker.mobile.core.ui.components.CategoryKeyModel
import com.ftracker.mobile.core.ui.components.CategoryKeyState
import com.ftracker.mobile.core.ui.components.CategoryKeyView

/**
 * One item per page of the Inbox category tray. A null slot is the More key. Pages rebind keys in place when
 * the category ids are unchanged, so a selection animates on the same view and the scroll position holds.
 */
class CategoryKeyPagerAdapter(
    private val onKeyClick: (CategoryKeyModel, View) -> Unit,
    private val onKeyLongClick: (CategoryKeyModel) -> Unit,
    private val onMoreClick: () -> Unit
) : RecyclerView.Adapter<CategoryKeyPagerAdapter.PageHolder>() {
    private var pages: List<List<CategoryKeyModel?>> = emptyList()

    class PageHolder(val grid: GridLayout) : RecyclerView.ViewHolder(grid)

    fun submit(next: List<List<CategoryKeyModel?>>): Unit {
        if (next == pages) {
            return
        }
        val previous: List<List<CategoryKeyModel?>> = pages
        val diff: DiffUtil.DiffResult = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
            override fun getOldListSize(): Int = previous.size

            override fun getNewListSize(): Int = next.size

            override fun areItemsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean {
                return oldItemPosition == newItemPosition
            }

            override fun areContentsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean {
                return previous[oldItemPosition] == next[newItemPosition]
            }

            override fun getChangePayload(oldItemPosition: Int, newItemPosition: Int): Any {
                return PAYLOAD_REBIND
            }
        }, false)
        pages = next
        diff.dispatchUpdatesTo(this)
    }

    override fun getItemCount(): Int = pages.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PageHolder {
        val grid: GridLayout = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_category_key_page, parent, false) as GridLayout
        return PageHolder(grid)
    }

    override fun onBindViewHolder(holder: PageHolder, position: Int): Unit {
        bindPage(holder.grid, pages[position])
    }

    private fun bindPage(grid: GridLayout, page: List<CategoryKeyModel?>): Unit {
        val sameKeys: Boolean = grid.childCount == page.size &&
            page.indices.all { index: Int -> isSameSlot(grid.getChildAt(index), page[index]) }
        if (sameKeys) {
            page.forEachIndexed { index: Int, key: CategoryKeyModel? ->
                if (key != null) {
                    (grid.getChildAt(index) as CategoryKeyView).bind(key)
                }
            }
            return
        }
        grid.removeAllViews()
        page.forEach { key: CategoryKeyModel? ->
            grid.addView(if (key == null) moreKey(grid.context) else categoryKey(grid.context, key))
        }
    }

    private fun isSameSlot(child: View, key: CategoryKeyModel?): Boolean {
        return if (key == null) {
            child.id == R.id.inbox_add_category_chip
        } else {
            child.id != R.id.inbox_add_category_chip && child.tag == key.categoryId
        }
    }

    private fun categoryKey(context: Context, model: CategoryKeyModel): CategoryKeyView {
        val view: CategoryKeyView = keyView(context, model)
        view.tag = model.categoryId
        view.setOnClickListener { button: View ->
            val current: CategoryKeyModel = view.boundModel() ?: return@setOnClickListener
            onKeyClick(current, button)
        }
        view.setOnLongClickListener {
            view.boundModel()?.let { current: CategoryKeyModel -> onKeyLongClick(current) }
            true
        }
        return view
    }

    private fun moreKey(context: Context): CategoryKeyView {
        val view: CategoryKeyView = keyView(
            context,
            CategoryKeyModel(null, context.getString(R.string.inbox_more_categories), null, CategoryKeyState.DEFAULT)
        )
        view.id = R.id.inbox_add_category_chip
        view.tag = null
        view.contentDescription = context.getString(R.string.inbox_more_categories_description)
        view.setOnClickListener { onMoreClick() }
        return view
    }

    companion object {
        private const val PAYLOAD_REBIND: String = "rebind"

        /** A key sized for one 4-column grid cell, with the tray's right/bottom gap. */
        fun keyView(context: Context, model: CategoryKeyModel): CategoryKeyView {
            val gap: Int = context.resources.getDimensionPixelSize(R.dimen.space_8)
            val view: CategoryKeyView = CategoryKeyView(context)
            view.bind(model)
            view.findViewById<View>(R.id.categoryKeyCard)?.layoutParams?.width = ViewGroup.LayoutParams.MATCH_PARENT
            val params: GridLayout.LayoutParams = GridLayout.LayoutParams()
            params.width = 0
            params.height = ViewGroup.LayoutParams.WRAP_CONTENT
            params.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
            params.setMargins(0, 0, gap, gap)
            view.layoutParams = params
            return view
        }

        /** Fixed pager height for [rows] rows: measured key height (all key states share it) plus the row gap. */
        fun pageHeight(context: Context, rows: Int): Int {
            val gap: Int = context.resources.getDimensionPixelSize(R.dimen.space_8)
            val probe: CategoryKeyView = keyView(
                context,
                CategoryKeyModel(null, context.getString(R.string.inbox_more_categories), null, CategoryKeyState.DEFAULT)
            )
            val unspecified: Int = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
            probe.measure(unspecified, unspecified)
            return rows.coerceAtLeast(1) * (probe.measuredHeight + gap)
        }
    }
}
