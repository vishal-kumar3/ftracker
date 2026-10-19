package com.ftracker.mobile.core.ui.components

import android.content.Context
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.content.withStyledAttributes
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.core.view.isVisible
import com.ftracker.mobile.R
import com.ftracker.mobile.databinding.ComponentListRowBinding

enum class ListRowTrailing { CHEVRON, SWITCH, VALUE }

data class ListRowModel(
    val title: String,
    val subtitle: String?,
    val iconRes: Int,
    val trailing: ListRowTrailing,
    val value: String? = null,
    val isChecked: Boolean = false
)

class ListRowView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : ConstraintLayout(context, attrs) {
    private val binding: ComponentListRowBinding = ComponentListRowBinding.inflate(
        LayoutInflater.from(context),
        this
    )
    private var onCheckedChange: ((Boolean) -> Unit)? = null
    private val switchDelegate: AccessibilityDelegateCompat = object : AccessibilityDelegateCompat() {
        override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfoCompat): Unit {
            super.onInitializeAccessibilityNodeInfo(host, info)
            info.className = android.widget.Switch::class.java.name
            info.isCheckable = true
            info.isChecked = binding.listRowSwitch.isChecked
        }
    }

    init {
        val horizontal: Int = resources.getDimensionPixelSize(R.dimen.space_16)
        val vertical: Int = resources.getDimensionPixelSize(R.dimen.space_12)
        setPadding(horizontal, vertical, horizontal, vertical)
        minimumHeight = resources.getDimensionPixelSize(R.dimen.space_64)
        isClickable = true
        isFocusable = true
        val ripple: android.util.TypedValue = android.util.TypedValue()
        context.theme.resolveAttribute(android.R.attr.selectableItemBackground, ripple, true)
        setBackgroundResource(ripple.resourceId)
        binding.listRowSwitch.isClickable = false
        binding.listRowSwitch.isFocusable = false
        binding.listRowSwitch.setOnCheckedChangeListener { _, isChecked: Boolean ->
            applySwitchState(isChecked)
            onCheckedChange?.invoke(isChecked)
        }
        setOnClickListener {
            if (binding.listRowSwitch.isVisible) {
                binding.listRowSwitch.toggle()
            }
        }
        context.withStyledAttributes(attrs, R.styleable.ListRowView) {
            val title: String? = getString(R.styleable.ListRowView_listRowTitle)
            val subtitle: String? = getString(R.styleable.ListRowView_listRowSubtitle)
            val icon: Int = getResourceId(R.styleable.ListRowView_listRowIcon, 0)
            val trailing: ListRowTrailing = ListRowTrailing.entries[
                getInt(R.styleable.ListRowView_listRowTrailing, ListRowTrailing.CHEVRON.ordinal)
            ]
            if (title != null && icon != 0) {
                bind(
                    ListRowModel(
                        title = title,
                        subtitle = subtitle,
                        iconRes = icon,
                        trailing = trailing
                    )
                )
            }
        }
    }

    fun setOnCheckedChange(listener: ((Boolean) -> Unit)?): Unit {
        onCheckedChange = listener
    }

    fun bind(model: ListRowModel): Unit {
        binding.listRowTitleView.text = model.title
        binding.listRowSubtitleView.isVisible = !model.subtitle.isNullOrBlank()
        binding.listRowSubtitleView.text = model.subtitle.orEmpty()
        binding.listRowIconView.setImageResource(model.iconRes)
        binding.listRowChevron.isVisible = model.trailing == ListRowTrailing.CHEVRON
        binding.listRowSwitch.isVisible = model.trailing == ListRowTrailing.SWITCH
        binding.listRowValue.isVisible = model.trailing == ListRowTrailing.VALUE
        binding.listRowValue.text = model.value.orEmpty()
        if (model.trailing == ListRowTrailing.SWITCH) {
            binding.listRowSwitch.setOnCheckedChangeListener(null)
            binding.listRowSwitch.isChecked = model.isChecked
            applySwitchState(model.isChecked)
            binding.listRowSwitch.setOnCheckedChangeListener { _, isChecked: Boolean ->
                applySwitchState(isChecked)
                onCheckedChange?.invoke(isChecked)
            }
            ViewCompat.setAccessibilityDelegate(this, switchDelegate)
        } else {
            ViewCompat.setStateDescription(this, null)
            ViewCompat.setAccessibilityDelegate(this, null)
        }
        val value: String? = if (model.trailing == ListRowTrailing.VALUE) model.value else null
        contentDescription = joinContentDescription(listOf(model.title, model.subtitle, value))
    }

    private fun applySwitchState(isChecked: Boolean): Unit {
        ViewCompat.setStateDescription(
            this,
            context.getString(if (isChecked) R.string.component_on else R.string.component_off)
        )
    }
}
